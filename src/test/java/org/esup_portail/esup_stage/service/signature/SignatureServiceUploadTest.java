package org.esup_portail.esup_stage.service.signature;

import org.esup_portail.esup_stage.config.properties.AppliProperties;
import org.esup_portail.esup_stage.config.properties.SignatureProperties;
import org.esup_portail.esup_stage.docaposte.DocaposteClient;
import org.esup_portail.esup_stage.dto.IdsListDto;
import org.esup_portail.esup_stage.dto.ResponseDto;
import org.esup_portail.esup_stage.enums.AppSignatureEnum;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.Avenant;
import org.esup_portail.esup_stage.model.CentreGestion;
import org.esup_portail.esup_stage.model.Convention;
import org.esup_portail.esup_stage.model.Etudiant;
import org.esup_portail.esup_stage.repository.AvenantJpaRepository;
import org.esup_portail.esup_stage.repository.CentreGestionJpaRepository;
import org.esup_portail.esup_stage.repository.ConventionJpaRepository;
import org.esup_portail.esup_stage.service.AppConfigService;
import org.esup_portail.esup_stage.service.ConventionService;
import org.esup_portail.esup_stage.service.MailerService;
import org.esup_portail.esup_stage.service.impression.ImpressionService;
import org.esup_portail.esup_stage.service.ldap.LdapService;
import org.esup_portail.esup_stage.webhook.esupsignature.service.WebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.*;

import reactor.core.publisher.Mono;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests unitaires de SignatureService.upload(...) :
 * - Chemin DOCAPOSTE : appelle DocaposteClient.upload et retourne count=1
 * - Chemin ESUPSIGNATURE : POST -> documentId, update convention + delete ancien documentId
 */
class SignatureServiceUploadTest {

    // SUT
    private SignatureService service;

    // Mocks dépendances
    private ConventionJpaRepository conventionRepo;
    private AvenantJpaRepository avenantRepo;
    private CentreGestionJpaRepository centreGestionRepo;
    private ConventionService conventionService;
    private ImpressionService impressionService;
    private WebhookService webhookService;
    private SignatureProperties signatureProperties;
    private AppliProperties appliProperties;
    private SignatureClient signatureClient;
    private LdapService ldapService;
    private MailerService mailerService;
    private AppConfigService appConfigService;
    private DocaposteClient docaposteClient;

    // WebClient (réel) avec ExchangeFunction stub
    private WebClient.Builder webClientBuilder;

    // Pour introspection des requêtes envoyées via WebClient pendant le test ESUPSIGNATURE
    private final List<String> httpTrace = new CopyOnWriteArrayList<>();

    // Corps renvoyé par le webhook de création (identifiant du document dans l'application de signature)
    private String postResponseBody = "DOC-ESUP-001";

    @BeforeEach
    void setup() {
        // Mocks
        conventionRepo = mock(ConventionJpaRepository.class);
        avenantRepo = mock(AvenantJpaRepository.class);
        centreGestionRepo = mock(CentreGestionJpaRepository.class);
        conventionService = mock(ConventionService.class);
        impressionService = mock(ImpressionService.class);
        webhookService = mock(WebhookService.class);
        signatureProperties = mock(SignatureProperties.class, RETURNS_DEEP_STUBS);
        appliProperties = mock(AppliProperties.class, RETURNS_DEEP_STUBS);
        signatureClient = mock(SignatureClient.class);
        ldapService = mock(LdapService.class);
        mailerService = mock(MailerService.class);
        appConfigService = mock(AppConfigService.class, RETURNS_DEEP_STUBS);
        docaposteClient = mock(DocaposteClient.class);

        // Pré-checks OK
        ResponseDto prechecksOk = mock(ResponseDto.class);
        when(prechecksOk.getError()).thenReturn(Collections.emptyList());
        when(conventionService.controleEmailTelephone(any(Convention.class))).thenReturn(prechecksOk);

        // WebClient avec ExchangeFunction maison (POST -> "DOC-ESUP-001", DELETE -> 200)
        ExchangeFunction fx = request -> {
            String method = request.method().name();
            URI url = request.url();
            httpTrace.add(method + " " + url);

            if ("POST".equals(method)) {
                // Retourne l'identifiant de document fourni par l'application de signature
                ClientResponse resp = ClientResponse
                        .create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, "text/plain; charset=UTF-8")
                        .body(postResponseBody)
                        .build();
                return Mono.just(resp);
            } else if ("DELETE".equals(method)) {
                ClientResponse resp = ClientResponse
                        .create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, "text/plain")
                        .body("")
                        .build();
                return Mono.just(resp);
            }
            // Par défaut 404 pour méthodes non attendues
            return Mono.just(ClientResponse.create(HttpStatus.NOT_FOUND).build());
        };
        webClientBuilder = WebClient.builder().exchangeFunction(fx);

        // Service sous test
        service = new SignatureService(webClientBuilder);

        // Injection des mocks (champs @Autowired privés)
        ReflectionTestUtils.setField(service, "conventionJpaRepository", conventionRepo);
        ReflectionTestUtils.setField(service, "avenantJpaRepository", avenantRepo);
        ReflectionTestUtils.setField(service, "centreGestionJpaRepository", centreGestionRepo);
        ReflectionTestUtils.setField(service, "conventionService", conventionService);
        ReflectionTestUtils.setField(service, "impressionService", impressionService);
        ReflectionTestUtils.setField(service, "webhookService", webhookService);
        ReflectionTestUtils.setField(service, "signatureProperties", signatureProperties);
        ReflectionTestUtils.setField(service, "appliProperties", appliProperties);
        ReflectionTestUtils.setField(service, "signatureClient", signatureClient);
        ReflectionTestUtils.setField(service, "ldapService", ldapService);
        ReflectionTestUtils.setField(service, "utilisateurJpaRepository", mock(org.esup_portail.esup_stage.repository.UtilisateurJpaRepository.class));
        ReflectionTestUtils.setField(service, "mailerService", mailerService);
        ReflectionTestUtils.setField(service, "appConfigService", appConfigService);
        ReflectionTestUtils.setField(service, "docaposteClient", docaposteClient);
    }

    // --------- Helpers de fabrication d’entités minimales ---------

    private Convention makeConvention(int id, boolean envoiDocSigne, String workflowId) {
        Convention c = new Convention();
        c.setId(id);
        Etudiant etu = new Etudiant();
        etu.setPrenom("Alice");
        etu.setNom("Durand");
        c.setEtudiant(etu);
        CentreGestion cg = new CentreGestion();
        cg.setCircuitSignature(workflowId);
        cg.setEnvoiDocumentSigne(envoiDocSigne);
        c.setCentreGestion(cg);
        return c;
    }

    private IdsListDto makeIdsDto(int... ids) {
        IdsListDto dto = mock(IdsListDto.class);
        List<Integer> list = new ArrayList<>();
        for (int id : ids) list.add(id);
        when(dto.getIds()).thenReturn(list);
        return dto;
    }

    // ---------------------- TESTS ----------------------

    @Test
    void upload_Docaposte() {
        // SignatureProperties
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.DOCAPOSTE);

        // Convention retournée par le repo
        Convention conv = makeConvention(1, false, "WF-001");
        when(conventionRepo.findById(1)).thenReturn(conv);

        // DocaposteClient: simule la mise à jour du documentId
        doAnswer(inv -> {
            Convention cArg = inv.getArgument(0);
            cArg.setDocumentId("DOC-DP-001");
            cArg.setDateEnvoiSignature(new Date());
            return null;
        }).when(docaposteClient).upload(eq(conv), isNull());

        // Exécute
        int count = service.upload(makeIdsDto(1), false);

        // Vérifs
        assertThat(count).isEqualTo(1);
        verify(conventionService).controleEmailTelephone(conv);
        verify(docaposteClient, times(1)).upload(eq(conv), isNull());
        // Pas d'appel WebClient dans ce chemin
        assertThat(httpTrace).isEmpty();
    }

    @Test
    void upload_EsupSignature() {
        // SignatureProperties pour ESUPSIGNATURE
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.ESUPSIGNATURE);
        when(signatureProperties.getWebhook().getUri()).thenReturn("http://webhook/esup/create");
        when(signatureProperties.getWebhook().getToken()).thenReturn("TOKEN123");
        when(signatureProperties.getEsupsignature().getUri()).thenReturn("http://esup-signature");

        // Convention avec un documentId existant -> doit déclencher le DELETE
        Convention conv = makeConvention(2, false, "WF-002");
        conv.setDocumentId("OLD-123");
        when(conventionRepo.findById(2)).thenReturn(conv);

        // Act
        int count = service.upload(makeIdsDto(2), false);

        // Assert
        assertThat(count).isEqualTo(1);

        // La convention doit être mise à jour avec le nouveau documentId et persistée
        ArgumentCaptor<Convention> saved = ArgumentCaptor.forClass(Convention.class);
        verify(conventionRepo, atLeastOnce()).saveAndFlush(saved.capture());
        Convention savedConv = saved.getValue();
        assertThat(savedConv.getDocumentId()).isEqualTo("DOC-ESUP-001");
        assertThat(savedConv.getDateEnvoiSignature()).isNotNull();

        // Trafic HTTP attendu : POST (création) puis DELETE (ancien)
        assertThat(httpTrace).anyMatch(s -> s.startsWith("POST ") && s.contains("http://webhook/esup/create") && s.contains("conventionid=2"));
        assertThat(httpTrace).anyMatch(s -> s.startsWith("DELETE ") && s.contains("http://esup-signature/signrequests/soft/OLD-123"));

        // Contrôles amont effectués
        verify(conventionService).controleEmailTelephone(conv);
    }

    // ---------------------- AVENANTS ----------------------

    private Avenant makeAvenant(int id, String loginEnvoiSignature, String documentId) {
        Avenant avenant = new Avenant();
        avenant.setId(id);
        avenant.setConvention(makeConvention(1, false, "WF-001"));
        avenant.setLoginEnvoiSignature(loginEnvoiSignature);
        avenant.setDocumentId(documentId);
        return avenant;
    }

    @Test
    void upload_avenant_Docaposte_enregistreExpediteurEtMarqueEnvoye() {
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.DOCAPOSTE);
        Avenant avenant = makeAvenant(5, "ancien.login", null);
        when(avenantRepo.findById(5)).thenReturn(avenant);
        doAnswer(inv -> {
            Avenant a = inv.getArgument(1);
            a.setDocumentId("DOC-DP-005");
            a.setDateEnvoiSignature(new Date());
            return null;
        }).when(docaposteClient).upload(any(Convention.class), eq(avenant));

        int count = service.upload(makeIdsDto(5), true, "nouveau.login");

        assertThat(count).isEqualTo(1);
        assertThat(avenant.getLoginEnvoiSignature()).isEqualTo("nouveau.login");
        assertThat(avenant.getDateEnvoiSignature()).isNotNull();
        assertThat(avenant.getDocumentId()).isEqualTo("DOC-DP-005");
    }

    @Test
    void upload_avenant_Docaposte_echecConserveAncienExpediteurEtRemonteUnMessageClair() {
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.DOCAPOSTE);
        Avenant avenant = makeAvenant(6, "ancien.login", "OLD-DOC");
        when(avenantRepo.findById(6)).thenReturn(avenant);
        doThrow(new IllegalStateException("service indisponible"))
                .when(docaposteClient).upload(any(Convention.class), eq(avenant));

        AppException exception = assertThrows(AppException.class,
                () -> service.upload(makeIdsDto(6), true, "nouveau.login"));

        // Message clair, qui nomme l'avenant et indique que le renvoi reste possible
        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(exception.getMessage()).contains("l'avenant 6").contains("réessayer");
        // L'ancien expéditeur est rétabli et l'avenant n'est pas marqué comme envoyé
        assertThat(avenant.getLoginEnvoiSignature()).isEqualTo("ancien.login");
        assertThat(avenant.getDateEnvoiSignature()).isNull();
        assertThat(avenant.getDocumentId()).isEqualTo("OLD-DOC");
    }

    @Test
    void upload_avenant_EsupSignature_ok_marqueEnvoye() {
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.ESUPSIGNATURE);
        when(signatureProperties.getWebhook().getUri()).thenReturn("http://webhook/esup/create");
        when(signatureProperties.getWebhook().getToken()).thenReturn("TOKEN123");
        Avenant avenant = makeAvenant(7, "ancien.login", null);
        when(avenantRepo.findById(7)).thenReturn(avenant);

        int count = service.upload(makeIdsDto(7), true, "nouveau.login");

        assertThat(count).isEqualTo(1);
        assertThat(avenant.getDocumentId()).isEqualTo("DOC-ESUP-001");
        assertThat(avenant.getDateEnvoiSignature()).isNotNull();
        assertThat(avenant.getLoginEnvoiSignature()).isEqualTo("nouveau.login");
        assertThat(httpTrace).anyMatch(s -> s.startsWith("POST ") && s.contains("avenantid=7"));
    }

    @Test
    void upload_avenant_EsupSignature_sansIdentifiantDocument_neMarquePasEnvoye() {
        when(signatureProperties.getAppSignatureType()).thenReturn(AppSignatureEnum.ESUPSIGNATURE);
        when(signatureProperties.getWebhook().getUri()).thenReturn("http://webhook/esup/create");
        when(signatureProperties.getWebhook().getToken()).thenReturn("TOKEN123");
        postResponseBody = "";
        Avenant avenant = makeAvenant(8, "ancien.login", null);
        when(avenantRepo.findById(8)).thenReturn(avenant);

        AppException exception = assertThrows(AppException.class,
                () -> service.upload(makeIdsDto(8), true, "nouveau.login"));

        assertThat(exception.getMessage()).contains("identifiant de document");
        assertThat(avenant.getDateEnvoiSignature()).isNull();
        assertThat(avenant.getDocumentId()).isNull();
        assertThat(avenant.getLoginEnvoiSignature()).isEqualTo("ancien.login");
    }
}
