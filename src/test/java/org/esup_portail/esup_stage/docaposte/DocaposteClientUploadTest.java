package org.esup_portail.esup_stage.docaposte;

import jakarta.xml.bind.JAXBElement;
import org.esup_portail.esup_stage.config.properties.AppliProperties;
import org.esup_portail.esup_stage.config.properties.SignatureProperties;
import org.esup_portail.esup_stage.docaposte.gen.*;
import org.esup_portail.esup_stage.enums.TypeSignatureEnum;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.*;
import org.esup_portail.esup_stage.repository.AvenantJpaRepository;
import org.esup_portail.esup_stage.repository.ConventionJpaRepository;
import org.esup_portail.esup_stage.service.FilenameSanitizerService;
import org.esup_portail.esup_stage.service.impression.ImpressionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.ws.client.core.WebServiceTemplate;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;

class DocaposteClientUploadTest{

    private DocaposteClient client;
    private SignatureProperties signatureProperties;
    private AppliProperties appliProperties;
    private ImpressionService impressionService;
    private ConventionJpaRepository conventionRepo;
    private AvenantJpaRepository avenantRepo;
    private WebServiceTemplate webServiceTemplate;

    // Comportement configurable du dépôt Docaposte (upload)
    private String uploadDocumentId = "DOC-12345";
    private boolean uploadMetaEnErreur = false;
    // Noms de fichier réellement déposés, dans l'ordre des envois
    private final List<String> filenames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        signatureProperties = mock(SignatureProperties.class, RETURNS_DEEP_STUBS);
        when(signatureProperties.getDocaposte().getSiren()).thenReturn("123456789");

        appliProperties = mock(AppliProperties.class, RETURNS_DEEP_STUBS);
        when(appliProperties.getMailer().getDeliveryAddress()).thenReturn(null);

        impressionService = mock(ImpressionService.class);
        conventionRepo = mock(ConventionJpaRepository.class);
        avenantRepo = mock(AvenantJpaRepository.class);

        webServiceTemplate = mock(WebServiceTemplate.class);
        when(webServiceTemplate.marshalSendAndReceive(any())).thenAnswer(inv -> {
            Object req = ((JAXBElement<?>) inv.getArgument(0));
            String local = ((JAXBElement<?>) req).getName().getLocalPart();
            ObjectFactory of = new ObjectFactory();
            return switch (local) {
                case "upload" -> {
                    Upload uploadRequest = ((JAXBElement<Upload>) req).getValue();
                    filenames.add(uploadRequest.getDataFileVO().getFilename());
                    UploadResponse r = new UploadResponse();
                    r.setReturn(uploadDocumentId);
                    yield of.createUploadResponse(r);
                }
                case "uploadMeta" -> {
                    if (uploadMetaEnErreur) {
                        throw new IllegalStateException("Echec de l'envoi des métadonnées");
                    }
                    yield of.createUploadMetaResponse(new UploadMetaResponse());
                }
                case "uploadOTPInformation" -> of.createUploadOTPInformationResponse(new UploadOTPInformationResponse());
                default -> null;
            };
        });

        client = new DocaposteClient(signatureProperties);
        client.appliProperties = appliProperties;
        client.impressionService = impressionService;
        client.conventionJpaRepository = conventionRepo;
        client.avenantJpaRepository = avenantRepo;
        client.filenameSanitizerService = new FilenameSanitizerService();
        client.setWebServiceTemplate(webServiceTemplate);

        doAnswer(inv -> {
            ByteArrayOutputStream os = inv.getArgument(2);
            os.write("%PDF\n".getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(impressionService).generateConventionAvenantPDF(any(), any(), any(), anyBoolean());

        when(impressionService.generateXmlData(any(Convention.class), eq(TypeSignatureEnum.serveur)))
                .thenReturn("<meta/>");
        when(impressionService.generateXmlData(any(Convention.class), eq(TypeSignatureEnum.otp)))
                .thenReturn("<otp/>");
    }

    @Test
    void upload_convention_ok() {
        Convention c = new Convention();
        c.setId(1);
        Etudiant etu = new Etudiant();
        etu.setPrenom("Alice"); etu.setNom("Durand");
        c.setEtudiant(etu);
        CentreGestion cg = new CentreGestion();
        cg.setCircuitSignature("WF-1");
        cg.setEnvoiDocumentSigne(false); // évite l’usage d’appliProperties mailer
        c.setCentreGestion(cg);

        client.upload(c, null);

        verify(webServiceTemplate, times(3)).marshalSendAndReceive(any());
        assertThat(c.getDocumentId()).isEqualTo("DOC-12345");
        assertThat(c.getDateEnvoiSignature()).isNotNull().isBeforeOrEqualsTo(new Date());

        ArgumentCaptor<Convention> cap = ArgumentCaptor.forClass(Convention.class);
        verify(conventionRepo).saveAndFlush(cap.capture());
        assertThat(cap.getValue().getDocumentId()).isEqualTo("DOC-12345");
    }

    @Test
    void upload_avenant_nomDeFichierHorodateEtDifferentAChaqueEnvoi() throws InterruptedException {
        Avenant avenant = avenant(7);

        client.upload(avenant.getConvention(), avenant);
        // Le nom de fichier est horodaté à la seconde : on attend pour garantir deux horodatages distincts
        Thread.sleep(1100);
        client.upload(avenant.getConvention(), avenant);

        assertThat(filenames).hasSize(2);
        assertThat(filenames.get(0)).matches("Avenant_7_Alice_Durand_\\d{8}_\\d{6}\\.pdf");
        assertThat(filenames.get(1)).matches("Avenant_7_Alice_Durand_\\d{8}_\\d{6}\\.pdf");
        assertThat(filenames.get(0)).isNotEqualTo(filenames.get(1));
    }

    @Test
    void upload_avenant_echecMetadonnees_neMarquePasCommeEnvoye() {
        uploadMetaEnErreur = true;
        Avenant avenant = avenant(8);

        assertThrows(IllegalStateException.class, () -> client.upload(avenant.getConvention(), avenant));

        // Le dossier est chez le prestataire mais l'avenant ne doit pas être marqué comme envoyé
        assertThat(avenant.getDateEnvoiSignature()).isNull();
        assertThat(avenant.getDocumentId()).isNull();
        verify(avenantRepo, never()).saveAndFlush(any(Avenant.class));
    }

    @Test
    void upload_avenant_sansIdentifiantDocument_neMarquePasCommeEnvoye() {
        uploadDocumentId = null;
        Avenant avenant = avenant(9);

        AppException exception = assertThrows(AppException.class, () -> client.upload(avenant.getConvention(), avenant));

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(avenant.getDateEnvoiSignature()).isNull();
        assertThat(avenant.getDocumentId()).isNull();
        verify(avenantRepo, never()).saveAndFlush(any(Avenant.class));
    }

    private Avenant avenant(int id) {
        Convention c = new Convention();
        c.setId(1);
        Etudiant etu = new Etudiant();
        etu.setPrenom("Alice"); etu.setNom("Durand");
        c.setEtudiant(etu);
        CentreGestion cg = new CentreGestion();
        cg.setCircuitSignature("WF-1");
        cg.setEnvoiDocumentSigne(false);
        c.setCentreGestion(cg);
        Avenant avenant = new Avenant();
        avenant.setId(id);
        avenant.setConvention(c);
        return avenant;
    }
}
