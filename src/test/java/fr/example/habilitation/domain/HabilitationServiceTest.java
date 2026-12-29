package fr.example.habilitation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Règles métier seules : ni Keycloak, ni base de données. */
class HabilitationServiceTest {

    private static final Auteur AUTEUR = new Auteur("admin", "admin-habilitations");
    private static final LocalDate JOUR = LocalDate.of(2027, 2, 1);

    private final RepositoryEnMemoire repository = new RepositoryEnMemoire();
    private final HabilitationService service = service("[0-9]{14}");
    private final HabilitationService.Annuaire annuaire = new HabilitationService.Annuaire() {

        @Override
        public boolean utilisateurExiste(String userId) {
            return "alice".equals(userId);
        }

        @Override
        public boolean clientExiste(String clientId) {
            return "app-demandes".equals(clientId);
        }
    };

    @Test
    void chaqueModificationEstTracee() {
        Habilitation h = service.creer(donnees("alice", "11111111111111", JOUR, true), annuaire, AUTEUR);
        service.modifier(h.getId(), 0L, donnees("alice", "11111111111111", JOUR.plusDays(9), true), annuaire, AUTEUR);
        service.revoquer(h.getId(), AUTEUR);
        service.revoquer(h.getId(), AUTEUR);
        assertEquals(Arrays.asList("CREATION", "MODIFICATION", "REVOCATION"), repository.traces);
        assertFalse(service.consulter(h.getId()).getDonnees().isEnabled());
    }

    @Test
    void doublonsEtDonneesInvalides() {
        DonneesHabilitation d = donnees("alice", "11111111111111", JOUR, true);
        service.creer(d, annuaire, AUTEUR);
        refuse(HabilitationException.Type.CONFLIT, () -> service.creer(d, annuaire, AUTEUR));
        refuse(HabilitationException.Type.INVALIDE,
                () -> service.creer(donnees("bob", "11111111111111", JOUR, true), annuaire, AUTEUR));
        refuse(HabilitationException.Type.INVALIDE,
                () -> service.creer(donnees("alice", "123", JOUR, true), annuaire, AUTEUR));
        refuse(HabilitationException.Type.INVALIDE,
                () -> service.creer(donnees("alice", "22222222222222", JOUR.minusDays(1), true), annuaire, AUTEUR));
        refuse(HabilitationException.Type.INVALIDE, () -> service.modifier("1", null, d, annuaire, AUTEUR));
        refuse(HabilitationException.Type.INTROUVABLE, () -> service.consulter("absent"));
    }

    /** Le format d'un DD reste à définir : il s'ajoute au SIRET par simple configuration. */
    @Test
    void formatSiretOuDd() {
        assertFalse(service.estAutorise("alice", "app-demandes", "DEMANDE", "075", "UPDATE"));
        HabilitationService avecDd = service("[0-9]{14}|[0-9]{3}");
        assertTrue(avecDd.estAutorise("alice", "app-demandes", "DEMANDE", "075", "UPDATE"));
        assertTrue(avecDd.estAutorise("alice", "app-demandes", "DEMANDE", "11111111111111", "UPDATE"));
        assertFalse(avecDd.estAutorise("alice", "app-demandes", "DEMANDE", "0755", "UPDATE"));
        assertFalse(avecDd.estAutorise("alice", "app-demandes", "DEMANDE", null, "UPDATE"));
    }

    private HabilitationService service(String format) {
        return new HabilitationService(repository, new Regles(format, Arrays.asList("READ", "UPDATE")), "realm");
    }

    /** Période du 1er février 2027 à la date de fin donnée. */
    private static DonneesHabilitation donnees(String user, String siret, LocalDate fin, boolean active) {
        return new DonneesHabilitation(user, "app-demandes", "DEMANDE", siret, "UPDATE", JOUR, fin, active);
    }

    private static void refuse(HabilitationException.Type type, org.junit.jupiter.api.function.Executable action) {
        assertEquals(type, assertThrows(HabilitationException.class, action).getType());
    }

    private static final class RepositoryEnMemoire implements HabilitationRepository {

        private final Map<String, Habilitation> lignes = new LinkedHashMap<>();
        private final List<String> traces = new ArrayList<>();

        @Override
        public Optional<Habilitation> chercher(String realmId, String id) {
            return Optional.ofNullable(lignes.get(id));
        }

        @Override
        public Optional<Habilitation> chercherCombinaison(String realmId, DonneesHabilitation donnees) {
            return lignes.values().stream().filter(h -> h.getDonnees().memeCombinaison(donnees)).findFirst();
        }

        @Override
        public List<Habilitation> rechercher(String realmId, Filtre filtre) {
            return new ArrayList<>(lignes.values());
        }

        @Override
        public Habilitation creer(String realmId, DonneesHabilitation donnees) {
            return enregistrer(new Habilitation(String.valueOf(lignes.size() + 1), 0, donnees));
        }

        @Override
        public Habilitation modifier(String realmId, String id, long version, DonneesHabilitation donnees) {
            return enregistrer(new Habilitation(id, version + 1, donnees));
        }

        private Habilitation enregistrer(Habilitation h) {
            lignes.put(h.getId(), h);
            return h;
        }

        @Override
        public void tracer(String realmId, String action, Habilitation etat, Auteur auteur) {
            traces.add(action);
        }

        @Override
        public boolean estAutorise(String realmId, String userId, String clientId, String resourceType,
                                   String resourceId, String permission) {
            return true;
        }
    }
}
