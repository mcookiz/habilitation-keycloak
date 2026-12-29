package fr.example.habilitation.serveur;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * API et politique sur un vrai serveur, préparé par deploy/configurer-realm.sh. Vide la table HABILITATION.
 *
 * <p>Avec -De2e.keycloakB=http://..., la révocation est aussi vérifiée sur un second noeud du cluster.</p>
 */
class HabilitationServeurIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String A = System.getProperty("e2e.keycloakA", "http://localhost:8080/auth");
    private static final String B = System.getProperty("e2e.keycloakB", "");
    private static final String SIRET = "11111111111111";

    private String admin;
    private String alice;
    private String aliceId;

    @BeforeEach
    void preparer() throws Exception {
        try (Connection c = base(); Statement s = c.createStatement()) {
            s.executeUpdate("DELETE FROM HABILITATION");
            s.executeUpdate("DELETE FROM HABILITATION_AUDIT");
        }
        admin = token("admin-habilitations", null);
        alice = token("app-demandes", "alice");
        aliceId = sujet(alice);
    }

    // ---- API d'administration

    @Test
    void cycleDeVieComplet() throws Exception {
        JsonNode creee = json(201, api("POST", "", habilitation(0, 0), admin));
        String id = creee.get("id").asText();
        assertTrue(creee.get("enabled").asBoolean());
        assertEquals(0, creee.get("version").asLong());

        assertEquals(creee, json(200, api("GET", "/" + id, null, admin)));
        assertEquals(1, json(200, api("GET", "?userId=" + aliceId, null, admin)).size());
        assertEquals(0, json(200, api("GET", "?userId=inconnu", null, admin)).size());

        ObjectNode modification = habilitation(0, 30);
        modification.put("version", 0);
        assertEquals(1, json(200, api("PUT", "/" + id, modification, admin)).get("version").asLong());
        // Même version une seconde fois : un autre administrateur est passé entre-temps.
        assertEquals(409, api("PUT", "/" + id, modification, admin).statut);

        assertEquals(204, api("DELETE", "/" + id, null, admin).statut);
        assertEquals(204, api("DELETE", "/" + id, null, admin).statut);
        assertFalse(json(200, api("GET", "/" + id, null, admin)).get("enabled").asBoolean());

        // Une combinaison révoquée se réactive par PUT, pas par un second POST.
        assertEquals(409, api("POST", "", habilitation(0, 0), admin).statut);
        modification.put("version", 2).put("enabled", true);
        assertTrue(json(200, api("PUT", "/" + id, modification, admin)).get("enabled").asBoolean());

        assertEquals("CREATION,MODIFICATION,REVOCATION,MODIFICATION", lire(
                "SELECT STRING_AGG(ACTION, ',' ORDER BY CHANGED_AT) FROM HABILITATION_AUDIT"
                + " WHERE AUTHOR_CLIENT_ID = 'admin-habilitations'"));
    }

    @Test
    void droitsDAdministration() throws Exception {
        assertEquals(401, api("GET", "", null, null).statut);
        assertEquals(401, api("GET", "", null, "faux").statut);
        assertEquals(403, api("GET", "", null, alice).statut);
        assertEquals(403, api("POST", "", habilitation(0, 0), alice).statut);
        // Une application métier, avec son propre compte de service
        assertEquals(403, api("POST", "", habilitation(0, 0), token("app-demandes", null)).statut);
        // Un administrateur connecté à une application métier : le rôle n'est pas dans ce token
        assertEquals(403, api("POST", "", habilitation(0, 0), token("app-demandes", "chef")).statut);
        assertEquals(200, api("GET", "", null, token("admin-habilitations", "chef")).statut);
        assertEquals("0", lire("SELECT COUNT(*) FROM HABILITATION"));
    }

    @Test
    void validationDesDonnees() throws Exception {
        assertEquals(400, api("POST", "", habilitation(1, 0), admin).statut);
        assertEquals(400, api("POST", "", habilitation(0, 0).put("resourceId", "123"), admin).statut);
        assertEquals(400, api("POST", "", habilitation(0, 0).put("permission", "ADMIN"), admin).statut);
        assertEquals(400, api("POST", "", habilitation(0, 0).put("validFrom", "31/12/2026"), admin).statut);
        assertEquals(400, api("POST", "", habilitation(0, 0).put("userId", "inconnu"), admin).statut);
        assertEquals(400, api("POST", "", habilitation(0, 0).put("clientId", "inconnu"), admin).statut);
        assertEquals(400, api("GET", "?max=100000", null, admin).statut);
        assertEquals(404, api("GET", "/inconnu", null, admin).statut);
        assertEquals("0", lire("SELECT COUNT(*) FROM HABILITATION"));
        assertEquals("0", lire("SELECT COUNT(*) FROM HABILITATION_AUDIT"));
    }

    /** Plusieurs créations simultanées de la même habilitation : une seule réussit, les autres ont un 409. */
    @Test
    void creationsConcurrentes() throws Exception {
        int n = 12;
        ExecutorService executor = Executors.newFixedThreadPool(n);
        CountDownLatch depart = new CountDownLatch(1);
        try {
            List<Future<Integer>> resultats = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                resultats.add(executor.submit(() -> {
                    depart.await();
                    return api("POST", "", habilitation(0, 0), admin).statut;
                }));
            }
            depart.countDown();
            int creees = 0;
            for (Future<Integer> r : resultats) {
                int statut = r.get();
                assertTrue(statut == 201 || statut == 409, "HTTP " + statut);
                creees += statut == 201 ? 1 : 0;
            }
            assertEquals(1, creees);
            assertEquals("1", lire("SELECT COUNT(*) FROM HABILITATION"));
            assertEquals("1", lire("SELECT COUNT(*) FROM HABILITATION_AUDIT"));
        } finally {
            executor.shutdownNow();
        }
    }

    // ---- Politique

    @Test
    void bornesInclusives() throws Exception {
        int[][] periodes = {{0, 0, 200}, {-5, 0, 200}, {0, 5, 200}, {1, 5, 403}, {-5, -1, 403}};
        ObjectNode h = habilitation(0, 0);
        String id = json(201, api("POST", "", h, admin)).get("id").asText();
        for (int i = 0; i < periodes.length; i++) {
            ObjectNode m = habilitation(periodes[i][0], periodes[i][1]);
            m.put("version", json(200, api("GET", "/" + id, null, admin)).get("version").asLong());
            assertEquals(200, api("PUT", "/" + id, m, admin).statut);
            assertEquals(periodes[i][2], evaluer(A, alice).statut, "période " + i);
        }
    }

    @Test
    void isolation() throws Exception {
        assertEquals(403, evaluer(A, alice).statut);
        json(201, api("POST", "", habilitation(0, 0), admin));

        Reponse ok = evaluer(A, alice);
        assertEquals(200, ok.statut, ok.corps);
        assertTrue(JSON.readTree(ok.corps).get("result").asBoolean());

        assertEquals(403, evaluer(A, token("app-demandes", "bob")).statut);
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#update", contexte("DEMANDE", "22222222222222")).statut);
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#read", contexte("DEMANDE", SIRET)).statut);
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#update", contexte("AGREMENT", SIRET)).statut);
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#read,update", contexte("DEMANDE", SIRET)).statut);
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#update", null).statut);
        assertEquals(403, uma(A, "app-agrements", alice, "AGREMENT#update", contexte("AGREMENT", SIRET)).statut);
        // Une application ne peut pas interroger la ressource d'une autre.
        assertEquals(403, uma(A, "app-agrements", alice, "DEMANDE#update", contexte("DEMANDE", SIRET),
                "app-demandes", null).statut);
        assertEquals(400, evaluer(A, alice + "x").statut);
        assertEquals(403, evaluer(A, token("app-demandes", null)).statut);
    }

    /**
     * Le contexte n'est pas signé : c'est l'authentification de l'application qui le garantit. Un utilisateur
     * qui appelle lui-même avec son token doit donc être refusé, même s'il est habilité.
     */
    @Test
    void unUtilisateurNePeutPasAppelerSansLApplication() throws Exception {
        json(201, api("POST", "", habilitation(0, 0), admin));
        assertEquals(200, evaluer(A, alice).statut);
        assertEquals(403, uma(A, null, alice, "DEMANDE#update", contexte("DEMANDE", SIRET),
                "app-demandes", "Bearer " + alice).statut);
        assertEquals(403, uma(A, null, alice, "DEMANDE#update", contexte("DEMANDE", SIRET),
                "app-demandes", "bEaReR " + alice).statut);
    }

    @Test
    void claimsInattendusRefuses() throws Exception {
        json(201, api("POST", "", habilitation(0, 0), admin));
        Map<String, List<String>> claims = contexte("DEMANDE", SIRET);
        claims.put("kc.realm.roles", java.util.Collections.singletonList("admin"));
        assertEquals(403, uma(A, "app-demandes", alice, "DEMANDE#update", claims).statut);
    }

    @Test
    void revocationImmediate() throws Exception {
        String id = json(201, api("POST", "", habilitation(0, 0), admin)).get("id").asText();
        List<String> noeuds = new ArrayList<>();
        noeuds.add(A);
        if (!B.isEmpty()) {
            noeuds.add(B);
        }
        for (int i = 0; i < 5; i++) {
            for (String noeud : noeuds) {
                assertEquals(200, evaluer(noeud, alice).statut, noeud);
            }
        }
        assertEquals(204, api("DELETE", "/" + id, null, admin).statut);
        for (int i = 0; i < 5; i++) {
            for (String noeud : noeuds) {
                assertEquals(403, evaluer(noeud, alice).statut, noeud);
            }
        }
    }

    // ---- Outils

    private ObjectNode habilitation(int debut, int fin) {
        LocalDate jour = LocalDate.now(ZoneId.of("Europe/Paris"));
        return JSON.createObjectNode().put("userId", aliceId).put("clientId", "app-demandes")
                .put("resourceType", "DEMANDE").put("resourceId", SIRET).put("permission", "UPDATE")
                .put("validFrom", jour.plusDays(debut).toString()).put("validUntil", jour.plusDays(fin).toString());
    }

    private static Map<String, List<String>> contexte(String type, String siret) {
        Map<String, List<String>> c = new LinkedHashMap<>();
        c.put("app.resource.type", java.util.Collections.singletonList(type));
        c.put("app.resource.siret", java.util.Collections.singletonList(siret));
        return c;
    }

    private static Reponse evaluer(String base, String token) throws Exception {
        return uma(base, "app-demandes", token, "DEMANDE#update", contexte("DEMANDE", SIRET));
    }

    private static Reponse uma(String base, String client, String token, String permission,
                               Map<String, List<String>> contexte) throws Exception {
        return uma(base, client, token, permission, contexte, client, null);
    }

    private static Reponse uma(String base, String client, String token, String permission,
                               Map<String, List<String>> contexte, String audience, String entete) throws Exception {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", "urn:ietf:params:oauth:grant-type:uma-ticket");
        f.put("audience", audience);
        f.put("permission", permission);
        f.put("subject_token", token);
        f.put("response_mode", "decision");
        if (contexte != null) {
            f.put("claim_token", Base64.getUrlEncoder().withoutPadding().encodeToString(JSON.writeValueAsBytes(contexte)));
            f.put("claim_token_format", "urn:ietf:params:oauth:token-type:jwt");
        }
        return http("POST", tokenEndpoint(base), formulaire(f), "application/x-www-form-urlencoded",
                entete != null ? entete : basic(client));
    }

    /** Token d'un utilisateur, ou du compte de service si utilisateur est nul. */
    private static String token(String client, String utilisateur) throws Exception {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", utilisateur == null ? "client_credentials" : "password");
        if (utilisateur != null) {
            f.put("username", utilisateur);
            f.put("password", utilisateur + "-dev");
        }
        Reponse r = http("POST", tokenEndpoint(A), formulaire(f), "application/x-www-form-urlencoded", basic(client));
        return json(200, r).get("access_token").asText();
    }

    private static Reponse api(String methode, String chemin, JsonNode corps, String token) throws Exception {
        return http(methode, A + "/realms/test/habilitations" + chemin,
                corps == null ? null : JSON.writeValueAsString(corps), "application/json",
                token == null ? null : "Bearer " + token);
    }

    private static Reponse http(String methode, String url, String corps, String type, String autorisation)
            throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setRequestMethod(methode);
        if (autorisation != null) {
            h.setRequestProperty("Authorization", autorisation);
        }
        if (corps != null) {
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", type);
            try (OutputStream out = h.getOutputStream()) {
                out.write(corps.getBytes(StandardCharsets.UTF_8));
            }
        }
        int statut = h.getResponseCode();
        ByteArrayOutputStream recu = new ByteArrayOutputStream();
        try (InputStream in = statut >= 400 ? h.getErrorStream() : h.getInputStream()) {
            byte[] t = new byte[4096];
            for (int n; in != null && (n = in.read(t)) != -1;) {
                recu.write(t, 0, n);
            }
        }
        return new Reponse(statut, recu.toString("UTF-8"));
    }

    private static JsonNode json(int attendu, Reponse r) throws Exception {
        assertEquals(attendu, r.statut, r.corps);
        return JSON.readTree(r.corps);
    }

    private static String sujet(String token) throws Exception {
        return JSON.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1])).get("sub").asText();
    }

    private static String basic(String client) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (client + ":" + client + "-secret").getBytes(StandardCharsets.UTF_8));
    }

    private static String tokenEndpoint(String base) {
        return base + "/realms/test/protocol/openid-connect/token";
    }

    private static String formulaire(Map<String, String> champs) throws Exception {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : champs.entrySet()) {
            s.append(s.length() == 0 ? "" : "&").append(e.getKey()).append('=')
                    .append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        return s.toString();
    }

    private static Connection base() throws Exception {
        return DriverManager.getConnection(
                System.getProperty("e2e.jdbcUrl", "jdbc:postgresql://localhost:5432/keycloak"),
                System.getProperty("e2e.dbUser", "keycloak"), System.getProperty("e2e.dbPassword", "keycloak-dev"));
    }

    private static String lire(String sql) throws Exception {
        try (Connection c = base(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            assertTrue(r.next());
            return r.getString(1);
        }
    }

    private static final class Reponse {

        private final int statut;
        private final String corps;

        private Reponse(int statut, String corps) {
            this.statut = statut;
            this.corps = corps;
        }
    }
}
