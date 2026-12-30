package fr.example.habilitation.serveur;

import static fr.example.habilitation.serveur.Http.formulaire;
import static fr.example.habilitation.serveur.Http.http;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import fr.example.habilitation.serveur.Http.Reponse;

/**
 * PostgreSQL et Keycloak 9.0.3 dans Docker, avec le JAR du projet déployé et le realm "test" configuré.
 *
 * <p>Démarré une seule fois, au premier test. Testcontainers supprime les conteneurs à la fin de la JVM.</p>
 */
final class Environnement {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final DockerImageName IMAGE_KEYCLOAK = DockerImageName.parse("quay.io/keycloak/keycloak:9.0.3");
    private static final DockerImageName IMAGE_POSTGRES = DockerImageName.parse("postgres:15-alpine");
    private static final int PORT = 8080;
    private static final String ADMIN = "admin";
    private static final String MOT_DE_PASSE = "admin-test";
    /** Large : l'image 9.0.3 n'existe qu'en amd64, donc émulée et lente sur un Mac Apple Silicon. */
    private static final Duration DEMARRAGE_MAX = Duration.ofMinutes(6);

    private static Environnement instance;

    private final Network reseau = Network.newNetwork();
    private final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(IMAGE_POSTGRES)
            .withDatabaseName("keycloak")
            .withUsername("keycloak")
            .withPassword("keycloak-test")
            .withNetwork(reseau)
            .withNetworkAliases("postgres");
    private final GenericContainer<?> keycloakA = keycloak();
    private GenericContainer<?> keycloakB;

    private Environnement() throws Exception {
        postgres.start();
        creerTableDecouverte();
        keycloakA.start();
        configurerRealm();
    }

    static synchronized Environnement demarrer() throws Exception {
        if (instance == null) {
            instance = new Environnement();
        }
        return instance;
    }

    private GenericContainer<?> keycloak() {
        Path jar = Paths.get(System.getProperty("e2e.jar", "target/habilitation-keycloak.jar"));
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException(jar.toAbsolutePath() + " est absent : lancer d'abord mvn package");
        }
        return new GenericContainer<>(IMAGE_KEYCLOAK)
                .withNetwork(reseau)
                .withEnv("DB_VENDOR", "postgres")
                .withEnv("DB_ADDR", "postgres")
                .withEnv("DB_DATABASE", postgres.getDatabaseName())
                .withEnv("DB_USER", postgres.getUsername())
                .withEnv("DB_PASSWORD", postgres.getPassword())
                .withEnv("KEYCLOAK_USER", ADMIN)
                .withEnv("KEYCLOAK_PASSWORD", MOT_DE_PASSE)
                // Même émetteur de tokens sur les deux noeuds, dont les ports sont différents. Cette adresse
                // n'a pas besoin d'exister : elle est seulement écrite dans les tokens.
                .withEnv("KEYCLOAK_FRONTEND_URL", "http://keycloak.test/auth")
                // Les noeuds se trouvent par la base de données et forment un vrai cluster.
                .withEnv("JGROUPS_DISCOVERY_PROTOCOL", "JDBC_PING")
                .withEnv("JGROUPS_DISCOVERY_PROPERTIES",
                        "datasource_jndi_name=java:jboss/datasources/KeycloakDS")
                .withCopyFileToContainer(MountableFile.forHostPath(jar, 0644),
                        "/opt/jboss/keycloak/standalone/deployments/habilitation-keycloak.jar")
                .withExposedPorts(PORT)
                .waitingFor(Wait.forHttp("/auth/realms/master").forPort(PORT).withStartupTimeout(DEMARRAGE_MAX));
    }

    String noeudA() {
        return adresse(keycloakA);
    }

    /** Démarre le second noeud au premier appel. */
    synchronized String noeudB() {
        if (keycloakB == null) {
            GenericContainer<?> noeud = keycloak();
            noeud.start();
            keycloakB = noeud;
        }
        return adresse(keycloakB);
    }

    private static String adresse(GenericContainer<?> noeud) {
        return "http://" + noeud.getHost() + ":" + noeud.getMappedPort(PORT) + "/auth";
    }

    /** Connexion directe à la base de Keycloak, pour vider les tables et vérifier leur contenu. */
    Connection base() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    /**
     * Table où les noeuds s'inscrivent pour se trouver (JDBC_PING). JGroups essaie de la créer lui-même, mais
     * avec un type VARBINARY que PostgreSQL ne connaît pas : sans cette étape, chaque noeud reste isolé.
     */
    private void creerTableDecouverte() throws SQLException {
        try (Connection c = base(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE JGROUPSPING (OWN_ADDR VARCHAR(200) NOT NULL, CLUSTER_NAME VARCHAR(200) NOT NULL,"
                    + " PING_DATA BYTEA, PRIMARY KEY (OWN_ADDR, CLUSTER_NAME))");
        }
    }

    /** Mêmes étapes que deploy/configurer-realm.sh, sans dépendre de curl ni de jq. */
    private void configurerRealm() throws Exception {
        Map<String, String> connexion = new LinkedHashMap<>();
        connexion.put("grant_type", "password");
        connexion.put("client_id", "admin-cli");
        connexion.put("username", ADMIN);
        connexion.put("password", MOT_DE_PASSE);
        String jeton = JSON.readTree(verifier(200, http("POST",
                noeudA() + "/realms/master/protocol/openid-connect/token", formulaire(connexion),
                "application/x-www-form-urlencoded", null))).get("access_token").asText();

        Path realm = Paths.get(System.getProperty("e2e.realm", "deploy/realm-test.json"));
        administrer("POST", "", new String(Files.readAllBytes(realm), StandardCharsets.UTF_8), jeton);
        proteger("app-demandes", "DEMANDE", jeton);
        proteger("app-agrements", "AGREMENT", jeton);
    }

    /** Crée la politique "habilitation" et la permission qui l'applique aux trois scopes de la ressource. */
    private void proteger(String clientId, String ressource, String jeton) throws Exception {
        JsonNode clients = JSON.readTree(administrer("GET", "/test/clients?clientId=" + clientId, null, jeton));
        String autorisations = "/test/clients/" + clients.get(0).get("id").asText() + "/authz/resource-server";

        ObjectNode politique = JSON.createObjectNode()
                .put("name", "Habilitation").put("type", "habilitation").put("logic", "POSITIVE");
        administrer("POST", autorisations + "/policy/habilitation", politique.toString(), jeton);

        ObjectNode permission = JSON.createObjectNode()
                .put("name", "Accès " + ressource).put("type", "scope").put("logic", "POSITIVE")
                .put("decisionStrategy", "UNANIMOUS");
        permission.putArray("resources").add(ressource);
        permission.putArray("scopes").add("read").add("update").add("delete");
        permission.putArray("policies").add("Habilitation");
        administrer("POST", autorisations + "/permission/scope", permission.toString(), jeton);
    }

    private String administrer(String methode, String chemin, String corps, String jeton) throws Exception {
        return verifier("GET".equals(methode) ? 200 : 201, http(methode, noeudA() + "/admin/realms" + chemin, corps,
                "application/json", "Bearer " + jeton));
    }

    private static String verifier(int attendu, Reponse reponse) {
        if (reponse.statut != attendu) {
            throw new IllegalStateException("Configuration du realm : HTTP " + reponse.statut + " " + reponse.corps);
        }
        return reponse.corps;
    }
}
