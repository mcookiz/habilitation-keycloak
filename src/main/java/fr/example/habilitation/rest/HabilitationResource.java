package fr.example.habilitation.rest;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;
import org.keycloak.representations.AccessToken;
import org.keycloak.services.ErrorResponseException;
import org.keycloak.services.managers.AppAuthManager;
import org.keycloak.services.managers.AuthenticationManager.AuthResult;

import fr.example.habilitation.HabilitationConfig;
import fr.example.habilitation.domain.Auteur;
import fr.example.habilitation.domain.DonneesHabilitation;
import fr.example.habilitation.domain.Filtre;
import fr.example.habilitation.domain.HabilitationException;
import fr.example.habilitation.domain.HabilitationService;

/** API d'administration. Une instance par requête. Chaque opération passe par {@link #executer}. */
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class HabilitationResource {

    static final String ROLE = "habilitation-admin";

    private final KeycloakSession session;
    private final HabilitationConfig config;
    private final RealmModel realm;

    HabilitationResource(KeycloakSession session, HabilitationConfig config) {
        this.session = session;
        this.config = config;
        this.realm = session.getContext().getRealm();
    }

    @POST
    public Response creer(HabilitationRequest corps) {
        return executer(auteur -> Response.status(Response.Status.CREATED)
                .entity(HabilitationResponse.de(service().creer(donnees(corps), annuaire(), auteur))).build());
    }

    @GET
    @Path("/{id}")
    public HabilitationResponse consulter(@PathParam("id") String id) {
        return executer(auteur -> HabilitationResponse.de(service().consulter(id)));
    }

    @GET
    public List<HabilitationResponse> rechercher(@QueryParam("userId") String userId,
                                                 @QueryParam("clientId") String clientId,
                                                 @QueryParam("resourceId") String resourceId,
                                                 @QueryParam("first") @DefaultValue("0") int premier,
                                                 @QueryParam("max") @DefaultValue("100") int nombre) {
        return executer(auteur -> service().rechercher(new Filtre(userId, clientId, resourceId, premier, nombre))
                .stream().map(HabilitationResponse::de).collect(Collectors.toList()));
    }

    @PUT
    @Path("/{id}")
    public HabilitationResponse modifier(@PathParam("id") String id, HabilitationRequest corps) {
        return executer(auteur -> HabilitationResponse.de(
                service().modifier(id, corps == null ? null : corps.version, donnees(corps), annuaire(), auteur)));
    }

    @DELETE
    @Path("/{id}")
    public Response revoquer(@PathParam("id") String id) {
        return executer(auteur -> {
            service().revoquer(id, auteur);
            return Response.noContent().build();
        });
    }

    /**
     * Vérifie les droits avant tout, puis traduit les erreurs métier. L'erreur doit rester une exception :
     * c'est elle qui fait annuler la transaction par Keycloak.
     */
    private <T> T executer(Function<Auteur, T> operation) {
        Auteur auteur = verifierAdministrateur();
        try {
            return operation.apply(auteur);
        } catch (HabilitationException e) {
            throw erreur(e);
        }
    }

    /**
     * Le rôle doit être dans le token ET toujours attribué au compte. Le premier contrôle écarte les tokens
     * émis pour une application qui n'a pas ce rôle dans son périmètre, le second les retraits récents.
     */
    private Auteur verifierAdministrateur() {
        AuthResult auth = new AppAuthManager().authenticateBearerToken(session, realm);
        if (auth == null) {
            throw new ErrorResponseException("unauthorized", "Token Bearer valide attendu",
                    Response.Status.UNAUTHORIZED);
        }
        AccessToken token = auth.getToken();
        RoleModel role = realm.getRole(ROLE);
        boolean dansToken = token.getRealmAccess() != null && token.getRealmAccess().isUserInRole(ROLE);
        if (role == null || !dansToken || !auth.getUser().hasRole(role)) {
            throw new ErrorResponseException("forbidden", "Rôle " + ROLE + " requis", Response.Status.FORBIDDEN);
        }
        return new Auteur(auth.getUser().getId(), token.getIssuedFor());
    }

    private static ErrorResponseException erreur(HabilitationException e) {
        switch (e.getType()) {
            case INTROUVABLE:
                return new ErrorResponseException("not_found", e.getMessage(), Response.Status.NOT_FOUND);
            case CONFLIT:
                return new ErrorResponseException("conflict", e.getMessage(), Response.Status.CONFLICT);
            default:
                return new ErrorResponseException("invalid_request", e.getMessage(), Response.Status.BAD_REQUEST);
        }
    }

    private HabilitationService service() {
        return config.service(session);
    }

    private HabilitationService.Annuaire annuaire() {
        return new HabilitationService.Annuaire() {

            @Override
            public boolean utilisateurExiste(String userId) {
                UserModel utilisateur = session.users().getUserById(userId, realm);
                return utilisateur != null && utilisateur.getServiceAccountClientLink() == null;
            }

            @Override
            public boolean clientExiste(String clientId) {
                return realm.getClientByClientId(clientId) != null;
            }
        };
    }

    private static DonneesHabilitation donnees(HabilitationRequest r) {
        if (r == null) {
            throw new HabilitationException(HabilitationException.Type.INVALIDE, "Corps JSON attendu");
        }
        return new DonneesHabilitation(r.userId, r.clientId, r.resourceType, r.resourceId, r.permission,
                date(r.validFrom), date(r.validUntil), r.enabled == null || r.enabled);
    }

    private static LocalDate date(String valeur) {
        try {
            return valeur == null ? null : LocalDate.parse(valeur);
        } catch (DateTimeParseException e) {
            throw new HabilitationException(HabilitationException.Type.INVALIDE, "Dates attendues au format yyyy-MM-dd");
        }
    }
}
