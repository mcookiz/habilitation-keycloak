package fr.example.habilitation.persistence;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.OptimisticLockException;
import javax.persistence.TypedQuery;

import org.keycloak.models.ModelDuplicateException;
import org.keycloak.models.ModelException;

import fr.example.habilitation.domain.Auteur;
import fr.example.habilitation.domain.DonneesHabilitation;
import fr.example.habilitation.domain.Filtre;
import fr.example.habilitation.domain.Habilitation;
import fr.example.habilitation.domain.HabilitationException;
import fr.example.habilitation.domain.HabilitationRepository;

/**
 * Utilise l'EntityManager et la transaction de la requête Keycloak. Une instance par requête :
 * l'EntityManager ne doit être ni partagé ni conservé.
 */
public class JpaHabilitationRepository implements HabilitationRepository {

    /*
     * CURRENT_DATE suivrait le fuseau de chaque JVM (le pilote JDBC le transmet à PostgreSQL) : deux noeuds
     * pourraient décider différemment autour de minuit. Le fuseau est donc explicite.
     */
    private static final String SQL_AUTORISATION =
            "SELECT COUNT(*) FROM {h-schema}HABILITATION"
            + " WHERE REALM_ID = :realmId AND USER_ID = :userId AND CLIENT_ID = :clientId"
            + " AND RESOURCE_TYPE = :resourceType AND RESOURCE_ID = :resourceId AND PERMISSION = :permission"
            + " AND ENABLED = TRUE"
            + " AND CAST(CURRENT_TIMESTAMP AT TIME ZONE :fuseau AS DATE) BETWEEN VALID_FROM AND VALID_UNTIL";

    private final EntityManager em;
    private final ZoneId fuseau;

    public JpaHabilitationRepository(EntityManager em, ZoneId fuseau) {
        this.em = em;
        this.fuseau = fuseau;
    }

    @Override
    public Optional<Habilitation> chercher(String realmId, String id) {
        return entite(realmId, id).map(HabilitationEntity::versDomaine);
    }

    private Optional<HabilitationEntity> entite(String realmId, String id) {
        return em.createQuery("SELECT h FROM HabilitationEntity h WHERE h.realmId = :realmId AND h.id = :id",
                HabilitationEntity.class)
                .setParameter("realmId", realmId)
                .setParameter("id", id)
                .getResultList().stream().findFirst();
    }

    @Override
    public Optional<Habilitation> chercherCombinaison(String realmId, DonneesHabilitation d) {
        return em.createQuery("SELECT h FROM HabilitationEntity h WHERE h.realmId = :realmId"
                + " AND h.userId = :userId AND h.clientId = :clientId AND h.resourceType = :resourceType"
                + " AND h.resourceId = :resourceId AND h.permission = :permission", HabilitationEntity.class)
                .setParameter("realmId", realmId)
                .setParameter("userId", d.getUserId())
                .setParameter("clientId", d.getClientId())
                .setParameter("resourceType", d.getResourceType())
                .setParameter("resourceId", d.getResourceId())
                .setParameter("permission", d.getPermission())
                .getResultList().stream().findFirst().map(HabilitationEntity::versDomaine);
    }

    @Override
    public List<Habilitation> rechercher(String realmId, Filtre filtre) {
        Map<String, String> criteres = new LinkedHashMap<>();
        criteres.put("realmId", realmId);
        criteres.put("userId", filtre.getUserId());
        criteres.put("clientId", filtre.getClientId());
        criteres.put("resourceId", filtre.getResourceId());
        criteres.values().removeIf(v -> v == null);

        // Les noms viennent du code ci-dessus ; les valeurs passent toujours en paramètres.
        String conditions = criteres.keySet().stream().map(n -> "h." + n + " = :" + n)
                .collect(Collectors.joining(" AND "));
        TypedQuery<HabilitationEntity> requete = em.createQuery("SELECT h FROM HabilitationEntity h WHERE "
                + conditions + " ORDER BY h.userId, h.clientId, h.resourceId, h.id", HabilitationEntity.class);
        criteres.forEach(requete::setParameter);
        return requete.setFirstResult(filtre.getPremier()).setMaxResults(filtre.getNombre())
                .getResultList().stream().map(HabilitationEntity::versDomaine).collect(Collectors.toList());
    }

    @Override
    public Habilitation creer(String realmId, DonneesHabilitation donnees) {
        HabilitationEntity entite = new HabilitationEntity(UUID.randomUUID().toString(), realmId, donnees);
        em.persist(entite);
        ecrire();
        return entite.versDomaine();
    }

    @Override
    public Habilitation modifier(String realmId, String id, long versionAttendue, DonneesHabilitation donnees) {
        HabilitationEntity entite = entite(realmId, id).orElseThrow(() ->
                new HabilitationException(HabilitationException.Type.INTROUVABLE, "Habilitation inconnue"));
        if (entite.getVersion() != versionAttendue) {
            throw versionDepassee();
        }
        entite.appliquer(donnees);
        ecrire();
        return entite.versDomaine();
    }

    /**
     * Envoie le SQL tout de suite, pour détecter les conflits avec une requête concurrente. Keycloak
     * enveloppe l'EntityManager et convertit les erreurs JPA en ModelException : attraper
     * PersistenceException ne suffirait pas.
     */
    private void ecrire() {
        try {
            em.flush();
        } catch (ModelDuplicateException e) {
            throw new HabilitationException(HabilitationException.Type.CONFLIT, "Cette combinaison existe déjà");
        } catch (ModelException e) {
            if (e.getCause() instanceof OptimisticLockException) {
                throw versionDepassee();
            }
            throw e;
        }
    }

    private static HabilitationException versionDepassee() {
        return new HabilitationException(HabilitationException.Type.CONFLIT,
                "Habilitation modifiée entre-temps : la relire avant de recommencer");
    }

    @Override
    public void tracer(String realmId, String action, Habilitation etat, Auteur auteur) {
        em.persist(new HabilitationAuditEntity(realmId, action, etat, auteur));
    }

    @Override
    public boolean estAutorise(String realmId, String userId, String clientId, String resourceType,
                               String resourceId, String permission) {
        Number nombre = (Number) em.createNativeQuery(SQL_AUTORISATION)
                .setParameter("realmId", realmId)
                .setParameter("userId", userId)
                .setParameter("clientId", clientId)
                .setParameter("resourceType", resourceType)
                .setParameter("resourceId", resourceId)
                .setParameter("permission", permission)
                .setParameter("fuseau", fuseau.getId())
                .getSingleResult();
        return nombre.intValue() == 1;
    }
}
