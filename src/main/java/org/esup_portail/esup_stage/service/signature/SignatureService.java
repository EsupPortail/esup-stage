package org.esup_portail.esup_stage.service.signature;

import lombok.extern.slf4j.Slf4j;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.esup_portail.esup_stage.config.properties.AppliProperties;
import org.esup_portail.esup_stage.config.properties.SignatureProperties;
import org.esup_portail.esup_stage.docaposte.DocaposteClient;
import org.esup_portail.esup_stage.dto.*;
import org.esup_portail.esup_stage.enums.AppSignatureEnum;
import org.esup_portail.esup_stage.enums.FolderEnum;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.*;
import org.esup_portail.esup_stage.repository.*;
import org.esup_portail.esup_stage.service.AppConfigService;
import org.esup_portail.esup_stage.service.ConventionService;
import org.esup_portail.esup_stage.service.MailerService;
import org.esup_portail.esup_stage.service.impression.ImpressionService;
import org.esup_portail.esup_stage.service.ldap.LdapService;
import org.esup_portail.esup_stage.service.ldap.model.LdapUser;
import org.esup_portail.esup_stage.service.signature.model.Historique;
import org.esup_portail.esup_stage.webhook.esupsignature.service.WebhookService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class SignatureService {

    private static final Logger logger = LogManager.getLogger(SignatureService.class);
    private final WebClient webClient;
    @Autowired
    private ConventionJpaRepository conventionJpaRepository;
    @Autowired
    private AvenantJpaRepository avenantJpaRepository;
    @Autowired
    private CentreGestionJpaRepository centreGestionJpaRepository;
    @Lazy
    @Autowired
    private ConventionService conventionService;
    @Autowired
    private ImpressionService impressionService;
    @Autowired
    private WebhookService webhookService;
    @Autowired
    private SignatureProperties signatureProperties;
    @Autowired
    private AppliProperties appliProperties;
    @Autowired
    private SignatureClient signatureClient;
    @Autowired
    private LdapService ldapService;
    @Autowired
    private UtilisateurJpaRepository utilisateurJpaRepository;
    @Autowired
    private MailerService mailerService;
    @Autowired
    private AppConfigService appConfigService;
    @Autowired(required = false)
    private DocaposteClient docaposteClient;

    // Compteurs de tentatives de récupération du PDF signé, en mémoire (pas de persistance BDD).
    // Remis à zéro au redémarrage de l'application ; bornés par le paramètre général nombreMaxTentativesRecuperationPdfSigne.
    private final Map<Integer, Integer> tentativesRecuperationConvention = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> tentativesRecuperationAvenant = new ConcurrentHashMap<>();

    public SignatureService(WebClient.Builder builder) {
        this.webClient = builder.build();
    }

    public byte[] getPublicPdf(Convention convention, Avenant avenant) {
        if (convention.getNomEtabRef() == null || convention.getAdresseEtabRef() == null) {
            CentreGestion centreGestionEtab = centreGestionJpaRepository.getCentreEtablissement();
            if (centreGestionEtab == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Centre de gestion de type établissement non trouvé");
            }
            convention.setNomEtabRef(centreGestionEtab.getNomCentre());
            convention.setAdresseEtabRef(centreGestionEtab.getAdresseComplete());
            conventionJpaRepository.saveAndFlush(convention);
        }
        ByteArrayOutputStream ou = new ByteArrayOutputStream();
        impressionService.generateConventionAvenantPDF(convention, avenant, ou, false);

        return ou.toByteArray();
    }

    public MetadataDto getPublicMetadata(Convention convention) {
        return getPublicMetadata(convention, null);
    }

    public MetadataDto getPublicMetadata(Convention convention, Integer idAvenant) {
        Avenant avenant;
        if (idAvenant != null) {
            avenant = avenantJpaRepository.findById(idAvenant).orElse(null);
        } else {
            avenant = null;
        }
        MetadataDto metadata = new MetadataDto();
        metadata.setTitle("Convention_" + convention.getId() + "_" + convention.getEtudiant().getNom() + "_" + convention.getEtudiant().getPrenom());
        if (avenant != null) {
            metadata.setTitle("Avenant_" + idAvenant + "_" + convention.getEtudiant().getNom() + "_" + convention.getEtudiant().getPrenom());
        }
        metadata.setCompanyname(convention.getNomEtabRef());
        metadata.setSchool(convention.getEtape().getLibelle());
        metadata.setWorkflowId(convention.getCentreGestion().getCircuitSignature());
        List<MetadataSignataireDto> signataires = new ArrayList<>();
        List<MetadataObservateurDto> observateurs = new ArrayList<>();

        // Ajoute la personne ayant envoyé la convention en signature en tant qu'observateur du parapheur
        LdapUser ldapUser;
        if (avenant != null) {
            ldapUser = ldapService.searchByLogin(avenant.getLoginEnvoiSignature());

        }else{
            ldapUser = ldapService.searchByLogin(convention.getLoginEnvoiSignature());
        }
        if (ldapUser != null && ldapUser.getMail() != null) {
            observateurs.add(new MetadataObservateurDto(ldapUser.getMail()));
        }

        convention.getCentreGestion().getSignataires().forEach(s -> {
            MetadataSignataireDto signataireDto = new MetadataSignataireDto();
            String phone = "";
            switch (s.getId().getSignataire()) {
                case etudiant:
                    Etudiant etudiant = convention.getEtudiant();
                    signataireDto.setName(etudiant.getNom());
                    signataireDto.setGivenname(etudiant.getPrenom());
                    signataireDto.setMail(impressionService.getOtpDataEmail(etudiant.getMail()));
                    phone = impressionService.getOtpDataPhoneNumber(convention.getTelPortableEtudiant());
                    signataireDto.setOrder(s.getOrdre());
                    break;
                case enseignant:
                    if(avenant != null){
                        if(avenant.getEnseignant() != null) {
                            Enseignant enseignantAvenant = avenant.getEnseignant();
                            signataireDto.setName(enseignantAvenant.getNom());
                            signataireDto.setGivenname(enseignantAvenant.getPrenom());
                            signataireDto.setMail(impressionService.getOtpDataEmail(enseignantAvenant.getMail()));
                            phone = impressionService.getOtpDataPhoneNumber(enseignantAvenant.getTel());
                            signataireDto.setOrder(s.getOrdre());
                            break;
                        }
                    }
                    Enseignant enseignant = convention.getEnseignant();
                    signataireDto.setName(enseignant.getNom());
                    signataireDto.setGivenname(enseignant.getPrenom());
                    signataireDto.setMail(impressionService.getOtpDataEmail(enseignant.getMail()));
                    phone = impressionService.getOtpDataPhoneNumber(enseignant.getTel());
                    signataireDto.setOrder(s.getOrdre());
                    break;
                case tuteur:
                    if(avenant != null){
                        if(avenant.getContact() != null) {
                            Contact tuteurAvenant = avenant.getContact();
                            signataireDto.setName(tuteurAvenant.getNom());
                            signataireDto.setGivenname(tuteurAvenant.getPrenom());
                            signataireDto.setMail(impressionService.getOtpDataEmail(tuteurAvenant.getMail()));
                            phone = impressionService.getOtpDataPhoneNumber(tuteurAvenant.getTel());
                            signataireDto.setOrder(s.getOrdre());
                            break;
                        }
                    }
                    Contact tuteur = convention.getContact();
                    signataireDto.setName(tuteur.getNom());
                    signataireDto.setGivenname(tuteur.getPrenom());
                    signataireDto.setMail(impressionService.getOtpDataEmail(tuteur.getMail()));
                    phone = impressionService.getOtpDataPhoneNumber(tuteur.getTel());
                    signataireDto.setOrder(s.getOrdre());
                    break;
                case signataire:
                    Contact signataire = convention.getSignataire();
                    signataireDto.setName(signataire.getNom());
                    signataireDto.setGivenname(signataire.getPrenom());
                    signataireDto.setMail(impressionService.getOtpDataEmail(signataire.getMail()));
                    phone = impressionService.getOtpDataPhoneNumber(signataire.getTel());
                    signataireDto.setOrder(s.getOrdre());
                    break;
                case viseur:
                    CentreGestion centreGestion = convention.getCentreGestion();
                    String mailViseur = centreGestion.getMailDelegataireViseur() != null && !centreGestion.getMailDelegataireViseur().isEmpty() ? centreGestion.getMailDelegataireViseur() : centreGestion.getMailViseur();
                    String nomViseur = centreGestion.getMailDelegataireViseur() != null && !centreGestion.getMailDelegataireViseur().isEmpty() ? centreGestion.getNomDelegataireViseur() : centreGestion.getNomViseur();
                    String prenomViseur = centreGestion.getMailDelegataireViseur() != null && !centreGestion.getMailDelegataireViseur().isEmpty() ? centreGestion.getPrenomDelegataireViseur() : centreGestion.getPrenomViseur();
                    signataireDto.setName(nomViseur);
                    signataireDto.setGivenname(prenomViseur);
                    signataireDto.setMail(impressionService.getOtpDataEmail(mailViseur));
                    phone = impressionService.getOtpDataPhoneNumber(centreGestion.getTelephone());
                    signataireDto.setOrder(s.getOrdre());
                    break;
            }
            if (signataireDto.getOrder() != 0) {
                signataireDto.setPhone(phone != null ? phone : "");
                signataires.add(signataireDto);
            }
        });

        metadata.setSignatory(signataires);
        metadata.setWatchers(observateurs);
        return metadata;
    }

    public int upload(IdsListDto idsListDto, boolean isAvenant) {
        return upload(idsListDto, isAvenant, null);
    }

    /**
     * Envoi en signature électronique d'une liste de conventions ou d'avenants.
     *
     * @param loginEnvoiSignature login de l'expéditeur ; il n'est conservé que si l'envoi réussit
     *                            (null : l'expéditeur n'est pas géré par cette méthode)
     */
    public int upload(IdsListDto idsListDto, boolean isAvenant, String loginEnvoiSignature) {
        logger.debug("----------------------------------| Envoi en signature de {} {} |----------------------------------", idsListDto.getIds().size(), isAvenant ? "avenants" : "conventions");
        AppSignatureEnum appSignature = signatureProperties.getAppSignatureType();
        if (appSignature == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La signature électronique n'est pas configurée");
        }
        if (idsListDto!=null && idsListDto.getIds().isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La liste est vide");
        }
        int count = 0;
        for (int id : idsListDto.getIds()) {
            Convention convention = null;
            Avenant avenant = null;
            String queryParam = "conventionid";
            if (isAvenant) {
                queryParam = "avenantid";
                avenant = avenantJpaRepository.findById(id);
                if (avenant != null) convention = avenant.getConvention();
            } else {
                convention = conventionJpaRepository.findById(id);
            }
            if (convention == null || (appSignature == AppSignatureEnum.DOCAPOSTE && convention.getCentreGestion().getCircuitSignature() == null)) {
                continue;
            }
            ResponseDto controles = conventionService.controleEmailTelephone(convention);
            if (!controles.getError().isEmpty()) {
                continue;
            }
            // Expéditeur précédent, conservé pour pouvoir le restaurer si l'envoi échoue
            String ancienLoginEnvoiSignature = isAvenant ? avenant.getLoginEnvoiSignature() : convention.getLoginEnvoiSignature();
            try{
                if (loginEnvoiSignature != null) {
                    // L'expéditeur doit être connu avant l'envoi : il est ajouté comme observateur du parapheur
                    if (isAvenant) {
                        avenant.setLoginEnvoiSignature(loginEnvoiSignature);
                        avenantJpaRepository.saveAndFlush(avenant);
                    } else {
                        convention.setLoginEnvoiSignature(loginEnvoiSignature);
                        conventionJpaRepository.saveAndFlush(convention);
                    }
                }
                switch (appSignature) {
                    case DOCAPOSTE:
                        logger.debug(" - Envoi de la convention {} dans Docaposte", convention.getId());
                        docaposteClient.upload(convention, avenant);
                        break;
                    case ESUPSIGNATURE:
                    case EXTERNE:
                        logger.debug(" - Envoi de la convention {} dans l'application de signature", convention.getId());
                        String documentId = webClient.post()
                                .uri(signatureProperties.getWebhook().getUri() + "?" + queryParam + "=" + id)
                                .header("Authorization", "Bearer " + signatureProperties.getWebhook().getToken())
                                .retrieve()
                                .bodyToMono(String.class)
                                .block();
                        if (documentId == null || documentId.isBlank()) {
                            // Sans identifiant de document, l'envoi n'a pas abouti : rien ne doit être marqué comme envoyé
                            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "L'application de signature n'a pas retourné d'identifiant de document : l'envoi en signature n'a pas abouti");
                        }
                        String previousDocumentId = isAvenant ? avenant.getDocumentId() : convention.getDocumentId();
                        if (previousDocumentId != null) {
                            // Pour ESUP-Signature, on supprime l'ancien avant de renseigner le nouveau
                            if (appSignature == AppSignatureEnum.ESUPSIGNATURE) {
                                webClient.delete()
                                        .uri(signatureProperties.getEsupsignature().getUri() + "/signrequests/soft/" + previousDocumentId)
                                        .retrieve()
                                        .bodyToMono(String.class)
                                        .block();
                            }
                            // remet à 0 les informations de signature
                            if(isAvenant){
                                avenant.setDateActualisationSignature(null);
                                avenant.setDateSignatureEtudiant(null);
                                avenant.setDateDepotEtudiant(null);
                                avenant.setDateSignatureEnseignant(null);
                                avenant.setDateDepotEnseignant(null);
                                avenant.setDateSignatureTuteur(null);
                                avenant.setDateDepotTuteur(null);
                                avenant.setDateSignatureSignataire(null);
                                avenant.setDateDepotSignataire(null);
                                avenant.setDateSignatureViseur(null);
                                avenant.setDateDepotViseur(null);
                            }else{
                                convention.setDateActualisationSignature(null);
                                convention.setDateSignatureEtudiant(null);
                                convention.setDateDepotEtudiant(null);
                                convention.setDateSignatureEnseignant(null);
                                convention.setDateDepotEnseignant(null);
                                convention.setDateSignatureTuteur(null);
                                convention.setDateDepotTuteur(null);
                                convention.setDateSignatureSignataire(null);
                                convention.setDateDepotSignataire(null);
                                convention.setDateSignatureViseur(null);
                                convention.setDateDepotViseur(null);
                            }
                        }
                        if (isAvenant) {
                            avenant.setDateEnvoiSignature(new Date());
                            avenant.setDocumentId(documentId);
                            avenantJpaRepository.saveAndFlush(avenant);
                            logger.info("Avenant de la convention {} envoyé à L'application de signature avec le documentId : {}", convention.getId(), documentId);
                        } else {
                            convention.setDateEnvoiSignature(new Date());
                            convention.setDocumentId(documentId);
                            conventionJpaRepository.saveAndFlush(convention);
                            logger.info("Document de la convention {} envoyé à L'application de signature avec le documentId : {}", convention.getId(), documentId);
                        }
                        break;
                }
                count++;
            }catch(Exception e){
                if (loginEnvoiSignature != null && !Objects.equals(ancienLoginEnvoiSignature, loginEnvoiSignature)) {
                    restaurerLoginEnvoiSignature(convention, avenant, ancienLoginEnvoiSignature, isAvenant);
                }
                throw echecEnvoi(id, isAvenant, e);
            }

        }
        logger.debug("----------------------------------| Fin de l'envoie en signature |----------------------------------");
        return count;
    }

    /**
     * Rétablit l'expéditeur précédent après un envoi échoué : le renvoi n'a pas abouti,
     * le nom de la personne qui avait envoyé ne doit pas être remplacé.
     */
    private void restaurerLoginEnvoiSignature(Convention convention, Avenant avenant, String ancienLoginEnvoiSignature, boolean isAvenant) {
        try {
            if (isAvenant) {
                avenant.setLoginEnvoiSignature(ancienLoginEnvoiSignature);
                avenantJpaRepository.saveAndFlush(avenant);
            } else {
                convention.setLoginEnvoiSignature(ancienLoginEnvoiSignature);
                conventionJpaRepository.saveAndFlush(convention);
            }
        } catch (Exception e) {
            logger.error("Impossible de rétablir l'expéditeur précédent ({}) après l'échec de l'envoi en signature", ancienLoginEnvoiSignature, e);
        }
    }

    /**
     * Construit l'erreur remontée à l'utilisateur quand un envoi en signature échoue.
     * Le message métier d'une {@link AppException} est conservé tel quel.
     */
    private AppException echecEnvoi(int id, boolean isAvenant, Exception e) {
        String libelle = isAvenant ? "l'avenant " : "la convention ";
        logger.error("Une erreur est survenue lors de l'envoi en signature de {}{} : {}", libelle, id, e.getMessage(), e);
        if (e instanceof AppException appException) {
            return appException;
        }
        return new AppException(HttpStatus.INTERNAL_SERVER_ERROR,
                "Erreur lors de l'envoi en signature de " + libelle + id + " : l'envoi n'a pas abouti, vous pouvez réessayer.");
    }

    public void updateHistorique(Convention convention) {
        if (convention == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Convention inexistante");
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(new Date());
        calendar.add(Calendar.MINUTE, -30);
        Date nowMinus30 = calendar.getTime();
        if (convention.getDateActualisationSignature() != null && nowMinus30.before(convention.getDateActualisationSignature())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Le rafraichissement des données n'est possible que toutes les 30 minutes");
        }
        AppSignatureEnum appSignature = signatureProperties.getAppSignatureType();
        if (appSignature == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La signature électronique n'est pas configurée");
        }

        try {
            List<Historique> historiques = new ArrayList<>();
            switch (appSignature) {
                case DOCAPOSTE:
                    historiques = docaposteClient.getHistorique(convention.getDocumentId(), convention.getCentreGestion().getSignataires());
                    break;
                case ESUPSIGNATURE:
                    historiques = webhookService.getHistorique(convention.getDocumentId(), convention);
                    break;
                case EXTERNE:
                    webhookService.getHistoriqueExterne(convention);
                    return;
            }
            setSignatureHistorique(convention, historiques);
        } catch (Exception e) {
            logger.error(e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur de la récupération de l'historique");
        }
    }

    public void updateHistorique(Avenant avenant) {
        if (avenant == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Avenant inexistant");
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(new Date());
        calendar.add(Calendar.MINUTE, -30);
        Date nowMinus30 = calendar.getTime();
        if (avenant.getDateActualisationSignature() != null && nowMinus30.before(avenant.getDateActualisationSignature())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Le rafraichissement des données n'est possible que toutes les 30 minutes");
        }
        AppSignatureEnum appSignature = signatureProperties.getAppSignatureType();
        if (appSignature == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La signature électronique n'est pas configurée");
        }

        try {
            List<Historique> historiques = new ArrayList<>();
            switch (appSignature) {
                case DOCAPOSTE:
                    historiques = docaposteClient.getHistorique(avenant.getDocumentId(), avenant.getConvention().getCentreGestion().getSignataires());
                    break;
                case ESUPSIGNATURE:
                    historiques = webhookService.getHistorique(avenant.getDocumentId(), avenant.getConvention());
                    break;
                case EXTERNE:
                    webhookService.getHistoriqueExterne(avenant);
                    return;
            }
            setSignatureHistorique(avenant, historiques);
        } catch (Exception e) {
            logger.error(e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur de la récupération de l'historique");
        }
    }

    public void setSignatureHistorique(Convention convention, List<Historique> historiques) {
        convention.setDateActualisationSignature(new Date());
        for (Historique historique : historiques) {
            switch (historique.getTypeSignataire()) {
                case etudiant:
                    convention.setDateSignatureEtudiant(historique.getDateSignature());
                    convention.setDateDepotEtudiant(historique.getDateDepot());
                    if (convention.getDateDepotEtudiant() == null && historique.getDateDepot() == null) {
                        convention.setDateDepotEtudiant(historique.getDateSignature());
                    }
                    break;
                case enseignant:
                    convention.setDateSignatureEnseignant(historique.getDateSignature());
                    convention.setDateDepotEnseignant(historique.getDateDepot());
                    if (convention.getDateDepotEnseignant() == null && historique.getDateDepot() == null) {
                        convention.setDateDepotEnseignant(historique.getDateSignature());
                    }
                    break;
                case tuteur:
                    convention.setDateSignatureTuteur(historique.getDateSignature());
                    convention.setDateDepotTuteur(historique.getDateDepot());
                    if (convention.getDateDepotTuteur() == null && historique.getDateDepot() == null) {
                        convention.setDateDepotTuteur(historique.getDateSignature());
                    }
                    break;
                case signataire:
                    convention.setDateSignatureSignataire(historique.getDateSignature());
                    convention.setDateDepotSignataire(historique.getDateDepot());
                    if (convention.getDateDepotSignataire() == null && historique.getDateDepot() == null) {
                        convention.setDateDepotSignataire(historique.getDateSignature());
                    }
                    break;
                case viseur:
                    convention.setDateSignatureViseur(historique.getDateSignature());
                    convention.setDateDepotViseur(historique.getDateDepot());
                    if (convention.getDateDepotViseur() == null && historique.getDateDepot() == null) {
                        convention.setDateDepotViseur(historique.getDateSignature());
                    }
                    break;
                default:
                    break;
            }
        }
        conventionJpaRepository.save(convention);

        if (convention.isAllSignedDateSetted()) {
            try {
                MetadataDto metadataDto = getPublicMetadata(convention);
                downloadSignedPdf(convention.getDocumentId(), metadataDto);
            } catch (Exception e) {
                logger.error("Échec de la récupération du PDF signé de la convention " + convention.getId() + ", nouvel essai lors de la tâche horaire", e);
            }
        }
    }

    public void setSignatureHistorique(Avenant avenant, List<Historique> historiques) {
        avenant.setDateActualisationSignature(new Date());
        for (Historique historique : historiques) {
            switch (historique.getTypeSignataire()) {
                case etudiant:
                    avenant.setDateSignatureEtudiant(historique.getDateSignature());
                    avenant.setDateDepotEtudiant(historique.getDateDepot());
                    if (avenant.getDateDepotEtudiant() == null && historique.getDateDepot() == null) {
                        avenant.setDateDepotEtudiant(historique.getDateSignature());
                    }
                    break;
                case enseignant:
                    avenant.setDateSignatureEnseignant(historique.getDateSignature());
                    avenant.setDateDepotEnseignant(historique.getDateDepot());
                    if (avenant.getDateDepotEnseignant() == null && historique.getDateDepot() == null) {
                        avenant.setDateDepotEnseignant(historique.getDateSignature());
                    }
                    break;
                case tuteur:
                    avenant.setDateSignatureTuteur(historique.getDateSignature());
                    avenant.setDateDepotTuteur(historique.getDateDepot());
                    if (avenant.getDateDepotTuteur() == null && historique.getDateDepot() == null) {
                        avenant.setDateDepotTuteur(historique.getDateSignature());
                    }
                    break;
                case signataire:
                    avenant.setDateSignatureSignataire(historique.getDateSignature());
                    avenant.setDateDepotSignataire(historique.getDateDepot());
                    if (avenant.getDateDepotSignataire() == null && historique.getDateDepot() == null) {
                        avenant.setDateDepotSignataire(historique.getDateSignature());
                    }
                    break;
                case viseur:
                    avenant.setDateSignatureViseur(historique.getDateSignature());
                    avenant.setDateDepotViseur(historique.getDateDepot());
                    if (avenant.getDateDepotViseur() == null && historique.getDateDepot() == null) {
                        avenant.setDateDepotViseur(historique.getDateSignature());
                    }
                    break;
                default:
                    break;
            }
        }
        avenantJpaRepository.save(avenant);

        // Si toutes les dates sont renseignées, on récupère le PDF signé.
        // L'échec du téléchargement ne bloque pas : la tâche horaire retentera (cf. recupererPdfSigneManquant).
        if (avenant.isAllSignedDateSetted()) {
            try {
                MetadataDto metadataDto = getPublicMetadata(avenant.getConvention(), avenant.getId());
                downloadSignedPdf(avenant.getDocumentId(), metadataDto);
            } catch (Exception e) {
                logger.error("Échec de la récupération du PDF signé de l'avenant {}, nouvel essai lors de la tâche horaire",avenant.getId(), e);
            }
        }
    }

    public String getSignatureFilePath(String filename) {
        return appliProperties.getDataDir() + FolderEnum.SIGNATURES + "/" + filename + "_signe.pdf";
    }

    public void downloadSignedPdf(String documentId, MetadataDto metadataDto) {
        InputStream inputStream = null;
        switch (signatureProperties.getAppSignatureType()) {
            case DOCAPOSTE:
                inputStream = docaposteClient.download(documentId);
                break;
            case ESUPSIGNATURE:
                inputStream = webhookService.download(documentId);
                break;
        }
        if (inputStream != null) {
            saveSignedFile(metadataDto, inputStream);
        }
    }

    public void saveSignedFile(MetadataDto metadataDto, InputStream inputStream) {
        Path uploadLocation = Paths.get(getSignatureFilePath(metadataDto.getTitle()));
        try {
            byte[] pdfBytes = validateSignedPdf(inputStream);
            Files.write(uploadLocation, pdfBytes);
        } catch (IOException e) {
            logger.error(e.getMessage(), e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur lors de l'enregistrement du PDF");
        }
    }

    private byte[] validateSignedPdf(InputStream inputStream) throws IOException {
        byte[] pdfBytes = inputStream.readAllBytes();
        if (pdfBytes.length < 5 || !"%PDF-".equals(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII))) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Le document signé doit être un PDF valide");
        }

        try (PdfDocument pdfDocument = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdfBytes)))) {
            if (pdfDocument.getNumberOfPages() < 1) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Le document signé doit contenir au moins une page");
            }
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            logger.warn("Document signé invalide", e);
            throw new AppException(HttpStatus.BAD_REQUEST, "Le document signé doit être un PDF valide");
        }
        return pdfBytes;
    }

    /**
     * Méthode pour mettre à jour automatiquement les conventions non signées.
     * Cette méthode est appelée par un scheduler pour mettre à jour les conventions non signées
     */

    @Transactional
    public void updateAuto(){
        log.info("Début de updateAuto()");
        List<Convention> conventionsNonSignee = conventionJpaRepository.findConventionNonSignees();
        log.info("Conventions à traiter trouvées : {}",
                conventionsNonSignee != null ? conventionsNonSignee.size() : "null");

        if (conventionsNonSignee != null && !conventionsNonSignee.isEmpty()) {
            int idx = 0;
            for (Convention convention : conventionsNonSignee) {
                try {
                    update(convention);
                } catch (Exception e) {
                    log.error("Erreur lors du traitement de la convention id={} : {}",
                            convention != null ? convention.getId() : "null", e.getMessage(), e);
                }
                idx++;
            }
        }

        // Reprise du téléchargement du PDF signé pour les conventions/avenants signés dont le fichier est absent
        recupererPdfSigneManquant();

        log.info("Fin de updateAuto()");
    }

    /**
     * Indique si le PDF signé est présent sur le serveur pour la convention.
     */
    public boolean isSignedPdfPresent(Convention convention) {
        if (convention == null || !convention.isAllSignedDateSetted()) {
            return false;
        }
        MetadataDto metadataDto = getPublicMetadata(convention);
        return Files.exists(Paths.get(getSignatureFilePath(metadataDto.getTitle())));
    }

    /**
     * Parcourt les conventions et avenants signés dont le PDF signé n'est pas encore présent sur le serveur
     * et tente de le télécharger auprès du prestataire de signature électronique.
     * <ul>
     *     <li>Succès : le fichier est stocké et plus aucune tentative n'est faite (idempotent via la présence du fichier).</li>
     *     <li>Échec : on incrémente un compteur en mémoire, on journalise, et on retentera à l'exécution suivante,
     *     dans la limite du paramètre général nombreMaxTentativesRecuperationPdfSigne.</li>
     * </ul>
     * Aucun mail n'est envoyé par cette reprise : la notification reste liée au premier passage à l'état signé.
     */
    public void recupererPdfSigneManquant() {
        int limite = appConfigService.getConfigGenerale().getNombreMaxTentativesRecuperationPdfSigne();
        log.info("Début de la reprise de récupération des PDF signés (limite {} tentatives)", limite);

        for (Convention convention : conventionJpaRepository.findConventionsSignees()) {
            try {
                MetadataDto metadataDto = getPublicMetadata(convention);
                if (Files.exists(Paths.get(getSignatureFilePath(metadataDto.getTitle())))) {
                    tentativesRecuperationConvention.remove(convention.getId());
                    continue;
                }
                if (tentativesRecuperationConvention.getOrDefault(convention.getId(), 0) >= limite) {
                    continue;
                }
                downloadSignedPdf(convention.getDocumentId(), metadataDto);
                if (Files.exists(Paths.get(getSignatureFilePath(metadataDto.getTitle())))) {
                    tentativesRecuperationConvention.remove(convention.getId());
                    log.info("PDF signé récupéré pour la convention id={}", convention.getId());
                } else {
                    int nb = tentativesRecuperationConvention.merge(convention.getId(), 1, Integer::sum);
                    log.warn("PDF signé toujours indisponible pour la convention id={} (tentative {}/{})", convention.getId(), nb, limite);
                }
            } catch (Exception e) {
                int nb = tentativesRecuperationConvention.merge(convention.getId(), 1, Integer::sum);
                log.error("Erreur lors de la récupération du PDF signé de la convention id={} (tentative {}/{}) : {}", convention.getId(), nb, limite, e.getMessage(), e);
            }
        }

        for (Avenant avenant : avenantJpaRepository.findAvenantsSignes()) {
            try {
                MetadataDto metadataDto = getPublicMetadata(avenant.getConvention(), avenant.getId());
                if (Files.exists(Paths.get(getSignatureFilePath(metadataDto.getTitle())))) {
                    tentativesRecuperationAvenant.remove(avenant.getId());
                    continue;
                }
                if (tentativesRecuperationAvenant.getOrDefault(avenant.getId(), 0) >= limite) {
                    continue;
                }
                downloadSignedPdf(avenant.getDocumentId(), metadataDto);
                if (Files.exists(Paths.get(getSignatureFilePath(metadataDto.getTitle())))) {
                    tentativesRecuperationAvenant.remove(avenant.getId());
                    log.info("PDF signé récupéré pour l'avenant id={}", avenant.getId());
                } else {
                    int nb = tentativesRecuperationAvenant.merge(avenant.getId(), 1, Integer::sum);
                    log.warn("PDF signé toujours indisponible pour l'avenant id={} (tentative {}/{})", avenant.getId(), nb, limite);
                }
            } catch (Exception e) {
                int nb = tentativesRecuperationAvenant.merge(avenant.getId(), 1, Integer::sum);
                log.error("Erreur lors de la récupération du PDF signé de l'avenant id={} (tentative {}/{}) : {}", avenant.getId(), nb, limite, e.getMessage(), e);
            }
        }

        log.info("Fin de la reprise de récupération des PDF signés");
    }

    public void update(Convention convention){
        AppSignatureEnum appSignature = signatureProperties.getAppSignatureType();
        try {
            List<Historique> historiques = new ArrayList<>();
            if (appSignature == AppSignatureEnum.EXTERNE) {
                webhookService.getHistoriqueExterne(convention);
                return;
            }
            historiques = switch (appSignature) {
                case DOCAPOSTE -> signatureClient.getHistorique(convention.getDocumentId(), convention.getCentreGestion().getSignataires());
                case ESUPSIGNATURE -> webhookService.getHistoriqueStatus(convention.getDocumentId(), convention);
                default -> historiques;
            };
            setSignatureHistorique(convention, historiques);

            if (convention.getDateSignatureEtudiant() != null
                    && convention.getDateSignatureTuteur() != null
                    && convention.getDateSignatureEnseignant() != null
                    && convention.getDateSignatureSignataire() != null
                    && convention.getDateSignatureViseur() != null) {
                // set le champ temConventionSignee à true si la convention est totalement signée
                convention.setTemConventionSignee(true);
                conventionJpaRepository.save(convention);
                log.info("Convention signée complètement. ID = {}", convention.getId());
                ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
                Utilisateur utilisateur = convention.getLoginEnvoiSignature() != null? utilisateurJpaRepository.findByLogin(convention.getLoginEnvoiSignature()): utilisateurJpaRepository.findOneByLogin(convention.getLoginValidation()) ;
                if(configAlerteMailDto.getAlerteGestionnaire().isConventionSignee()){
                    if(convention.getCentreGestion().isOnlyMailCentreGestion()){
                        //si le paramètre OnlyMailCentreGestion est activé on envoi à l'adresse du centre de gestion
                        mailerService.sendAlerteValidation(convention.getCentreGestion().getMail() , convention, null, utilisateur, "CONVENTION_SIGNEE");
                    }else{
                        // sinon on envoi le mail aux gestionnaires
                        List<PersonnelCentreGestion> personnels = convention.getCentreGestion().getPersonnels();
                        assert personnels != null;
                        for (PersonnelCentreGestion personnel : personnels) {
                            if (mailerService.isAlerteActif(personnel, "CONVENTION_SIGNEE")) {
                                mailerService.sendAlerteValidation(personnel.getMail(), convention, null, utilisateur, "CONVENTION_SIGNEE");
                            }
                        }
                    }
                }
                if(configAlerteMailDto.getAlerteEtudiant().isConventionSignee()){
                    //envoi d'un mail à l'étudiant pour l'informer que la convention est signée
                    mailerService.sendAlerteValidation(convention.getEtudiant().getMail(),convention, null, utilisateur, "CONVENTION_SIGNEE");
                }
                if (configAlerteMailDto.getAlerteEnseignant().isConventionSignee() && convention.getEnseignant() != null) {
                    //envoi d'un mail à l'enseignant pour l'informer que la convention est signée
                    mailerService.sendAlerteValidation(convention.getEnseignant().getMail(),convention, null, utilisateur, "CONVENTION_SIGNEE");
                }
            }

            //Suppression de la convention pour esup-signature si elle est signée et que le paramètre de suppression automatique est activé
            if (signatureProperties.getAppSignatureType() == AppSignatureEnum.ESUPSIGNATURE) {
                if( convention.isTemConventionSignee() && appConfigService.getConfigSignature().isSupprimerConventionUneFoisSigneEsupSignature()){
                    webClient.delete()
                            .uri(signatureProperties.getEsupsignature().getUri() + "/signrequests/soft/" + convention.getDocumentId())
                            .retrieve()
                            .bodyToMono(String.class)
                            .block();
                }
            }
        } catch (Exception e) {
            logger.error(e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur de la récupération de l'historique");
        }
    }

    public void update(Avenant avenant){
        AppSignatureEnum appSignature = signatureProperties.getAppSignatureType();
        try {
            List<Historique> historiques = new ArrayList<>();
            if (appSignature == AppSignatureEnum.EXTERNE) {
                webhookService.getHistoriqueExterne(avenant);
                return;
            }
            historiques = switch (appSignature) {
                case DOCAPOSTE -> signatureClient.getHistorique(avenant.getDocumentId(), avenant.getConvention().getCentreGestion().getSignataires());
                case ESUPSIGNATURE -> webhookService.getHistorique(avenant.getDocumentId(), avenant.getConvention());
                default -> historiques;
            };
            setSignatureHistorique(avenant, historiques);
        } catch (Exception e) {
            logger.error(e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur de la récupération de l'historique");
        }
    }
}
