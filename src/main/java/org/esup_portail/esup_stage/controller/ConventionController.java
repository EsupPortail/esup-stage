package org.esup_portail.esup_stage.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.esup_portail.esup_stage.config.properties.SignatureProperties;
import org.esup_portail.esup_stage.dto.*;
import org.esup_portail.esup_stage.enums.AppFonctionEnum;
import org.esup_portail.esup_stage.enums.AppSignatureEnum;
import org.esup_portail.esup_stage.enums.DroitEnum;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.*;
import org.esup_portail.esup_stage.model.helper.UtilisateurHelper;
import org.esup_portail.esup_stage.repository.*;
import org.esup_portail.esup_stage.security.ServiceContext;
import org.esup_portail.esup_stage.security.interceptor.Secure;
import org.esup_portail.esup_stage.service.AppConfigService;
import org.esup_portail.esup_stage.service.ConventionService;
import org.esup_portail.esup_stage.service.MailerService;
import org.esup_portail.esup_stage.service.impression.ImpressionService;
import org.esup_portail.esup_stage.service.signature.SignatureService;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@ApiController
@RequestMapping("/conventions")
public class  ConventionController {

    private static final Logger logger = LogManager.getLogger(ConventionController.class);

    @Autowired
    ConventionRepository conventionRepository;

    @Autowired
    ConventionJpaRepository conventionJpaRepository;

    @Autowired
    TypeConventionJpaRepository typeConventionJpaRepository;

    @Autowired
    LangueConventionJpaRepository langueConventionJpaRepository;

    @Autowired
    PaysJpaRepository paysJpaRepository;
    @Autowired
    ThemeJpaRepository themeJpaRepository;
    @Autowired
    TempsTravailJpaRepository tempsTravailJpaRepository;
    @Autowired
    UniteGratificationJpaRepository uniteGratificationJpaRepository;
    @Autowired
    UniteDureeJpaRepository uniteDureeJpaRepository;
    @Autowired
    DeviseJpaRepository deviseJpaRepository;
    @Autowired
    ModeVersGratificationJpaRepository modeVersGratificationJpaRepository;
    @Autowired
    OrigineStageJpaRepository origineStageJpaRepository;
    @Autowired
    NatureTravailJpaRepository natureTravailJpaRepository;
    @Autowired
    ModeValidationStageJpaRepository modeValidationStageJpaRepository;
    @Autowired
    StructureJpaRepository structureJpaRepository;
    @Autowired
    ServiceJpaRepository serviceJpaRepository;
    @Autowired
    ContactJpaRepository contactJpaRepository;
    @Autowired
    EnseignantJpaRepository enseignantJpaRepository;

    @Autowired
    CentreGestionJpaRepository centreGestionJpaRepository;

    @Autowired
    HistoriqueValidationJpaRepository historiqueValidationJpaRepository;

    @Autowired
    AvenantJpaRepository avenantJpaRepository;

    @Autowired
    AppConfigService appConfigService;

    @Autowired
    ImpressionService impressionService;

    @Autowired
    ConventionService conventionService;

    @Autowired
    SignatureService signatureService;

    @Autowired
    SignatureProperties signatureProperties;

    @Autowired
    MailerService mailerService;

    @Autowired
    PeriodeStageJpaRepository periodeStageJpaRepository;


    @GetMapping
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public PaginatedResponse<ConventionListDto> search(@RequestParam(name = "page", defaultValue = "1") int page, @RequestParam(name = "perPage", defaultValue = "50") int perPage, @RequestParam("predicate") String predicate, @RequestParam(name = "sortOrder", defaultValue = "asc") String sortOrder, @RequestParam(name = "filters", defaultValue = "{}") String filters, HttpServletResponse response) {
        filters = addUserContextFilter(filters);

        PaginatedResponse<ConventionListDto> paginatedResponse = new PaginatedResponse<>();
        paginatedResponse.setTotal(conventionRepository.count(filters));
        paginatedResponse.setData(conventionRepository.findPaginated(page, perPage, predicate, sortOrder, filters)
                .stream()
                .map(ConventionListDto::from)
                .toList());
        return paginatedResponse;
    }

    @GetMapping(value = "/export/excel", produces = "application/vnd.ms-excel")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<byte[]> exportExcel(@RequestParam(name = "headers", defaultValue = "{}") String headers, @RequestParam("predicate") String predicate, @RequestParam(name = "sortOrder", defaultValue = "asc") String sortOrder, @RequestParam(name = "filters", defaultValue = "{}") String filters, HttpServletResponse response) {
        filters = addUserContextFilter(filters);
        byte[] bytes = conventionRepository.exportExcel(headers, predicate, sortOrder, filters);
        return ResponseEntity.ok().body(bytes);
    }

    @GetMapping(value = "/export/csv", produces = MediaType.TEXT_PLAIN_VALUE)
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<String> exportCsv(@RequestParam(name = "headers", defaultValue = "{}") String headers, @RequestParam("predicate") String predicate, @RequestParam(name = "sortOrder", defaultValue = "asc") String sortOrder, @RequestParam(name = "filters", defaultValue = "{}") String filters, HttpServletResponse response) {
        filters = addUserContextFilter(filters);
        StringBuilder csv = conventionRepository.exportCsv(headers, predicate, sortOrder, filters);
        return ResponseEntity.ok().body(csv.toString());
    }

    @GetMapping("/brouillon")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public Convention getBrouillon() {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        Convention convention = conventionJpaRepository.findBrouillon(utilisateur.getLogin());
        if (convention == null) {
            convention = new Convention();
        }
        return convention;
    }

    @GetMapping("/annees")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public List<AnneeUniversitaireDto> getListAnnees() {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        List<AnneeUniversitaireDto> results = new ArrayList<>();
        List<String> annees;
        if (!UtilisateurHelper.isRole(utilisateur, Role.ADM)) {
            if (UtilisateurHelper.isRole(utilisateur, Role.RESP_GES) || UtilisateurHelper.isRole(utilisateur, Role.GES)) {
                annees = conventionJpaRepository.getGestionnaireAnnees(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur));
            } else if (UtilisateurHelper.isRole(utilisateur, Role.ENS)) {
                annees = conventionJpaRepository.getEnseignantAnnees(utilisateur.getUid());
            } else if (UtilisateurHelper.isRole(utilisateur, Role.ETU)) {
                annees = conventionJpaRepository.getEtudiantAnnees(utilisateur.getUid());
            } else {
                annees = conventionJpaRepository.getAnnees();
            }
        } else {
            annees = conventionJpaRepository.getAnnees();
        }
        String anneeEnCours = appConfigService.getAnneeUniv();
        for (String anneeLibelle : annees) {
            String annee = appConfigService.getAnneeUnivFromLibelle(anneeLibelle);
            AnneeUniversitaireDto anneeUniversitaireDto = new AnneeUniversitaireDto(annee, anneeLibelle);
            if (annee.equals(anneeEnCours)) {
                anneeUniversitaireDto.setAnneeEnCours(true);
            }
            results.add(anneeUniversitaireDto);
        }
        if (results.stream().noneMatch(AnneeUniversitaireDto::isAnneeEnCours)) {
            results.add(new AnneeUniversitaireDto(anneeEnCours, appConfigService.getAnneeUnivLibelle(anneeEnCours), true));
        }
        return results;
    }

    @GetMapping("/{id}")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public Convention getById(@PathVariable("id") int id) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        // Pour les étudiants on vérifie que c'est une de ses conventions
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (UtilisateurHelper.isRole(utilisateur, Role.ETU) && !utilisateur.getUid().equals(convention.getEtudiant().getIdentEtudiant())) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        convention.setDocumentSigneDisponible(signatureService.isSignedPdfPresent(convention));
        return convention;
    }

    @PostMapping
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.CREATION})
    public Convention create(@Valid @RequestBody ConventionFormDto conventionFormDto) {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        // Création d'un brouillon uniquement s'il n'y en a pas un déjà existant
        if (conventionJpaRepository.findBrouillon(utilisateur.getLogin()) != null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Vous avez déjà une convention en cours de création. Veuillez rafraichir la page.");
        }
        Convention convention = new Convention();
        convention.setNomenclature(new ConventionNomenclature());
        convention.setValidationCreation(false);
        conventionService.setConventionData(convention, conventionFormDto);
        convention.setValeurNomenclature();
        try {
            convention = conventionJpaRepository.saveAndFlush(convention);
        } catch (DataIntegrityViolationException e) {
            // Création concurrente (TOCTOU) : la contrainte d'unicité du brouillon par loginCreation a été violée.
            // On ne convertit l'erreur que si elle vient bien du brouillon : les autres violations
            // d'intégrité (FK, NOT NULL...) doivent remonter telles quelles.
            if (isBrouillonUniqueViolation(e) || conventionJpaRepository.findBrouillon(utilisateur.getLogin()) != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "Vous avez déjà une convention en cours de création. Veuillez rafraichir la page.");
            }
            throw e;
        }
        return convention;
    }

    /**
     * Détecte la violation de l'index unique {@code uk_convention_brouillon_login}.
     * Le nom de l'index figure dans le message MySQL/MariaDB
     * (« Duplicate entry ... for key 'Convention.uk_convention_brouillon_login' »).
     */
    private static boolean isBrouillonUniqueViolation(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null
                && (message.contains("uk_convention_brouillon_login") || message.contains("loginCreationBrouillon"));
    }

    @PutMapping("/{id}")
    @Secure(fonctions = AppFonctionEnum.CONVENTION, droits = {DroitEnum.MODIFICATION})
    public Convention update(@PathVariable("id") int id, @Valid @RequestBody ConventionFormDto conventionFormDto) {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        conventionService.setConventionData(convention, conventionFormDto);
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);

        if (convention.isValidationCreation()) {
            if (UtilisateurHelper.isRole(utilisateur, Role.ETU)) {
                ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
                boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isModificationConventionEtudiant();
                boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isModificationConventionEtudiant();
                boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isModificationConventionEtudiant();
                boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isModificationConventionEtudiant();
                 mailerService.sendValidationMail(convention, null, utilisateur, TemplateMail.CODE_ETU_MODIF_CONVENTION, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
            } else if (UtilisateurHelper.isRole(utilisateur, Role.GES)) {
                ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
                boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isModificationConventionGestionnaire();
                boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isModificationConventionGestionnaire();
                boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isModificationConventionGestionnaire();
                boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isModificationConventionGestionnaire();
                 mailerService.sendValidationMail(convention, null, utilisateur, TemplateMail.CODE_GES_MODIF_CONVENTION, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
            }
        }
        return convention;
    }

    @PatchMapping("/{id}")
    @Secure(fonctions = AppFonctionEnum.CONVENTION, droits = {DroitEnum.MODIFICATION})
    public Convention singleFieldUpdate(@PathVariable("id") int id, @Valid @RequestBody ConventionSingleFieldDto conventionSingleFieldDto) {
        Convention convention = conventionJpaRepository.findById(id);
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, utilisateur);
        setSingleFieldData(convention, conventionSingleFieldDto, utilisateur);
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);
        return convention;
    }

    @GetMapping("/{annee}/en-attente-validation-alerte")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE}, forbiddenEtu = true)
    public int countConventionEnAttente(@PathVariable("annee") String annee) {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        List<Convention> conventions;
        boolean isEnseignant = false;
        // Récupération des conventions en attente de validation, pédagogique pour les enseignants, administrative pour les gestionnaires.
        // Aligné sur le filtre liste : GES/RESP_GES prime sur ENS en cas de cumul de rôles.
        if (!UtilisateurHelper.isRole(utilisateur, Role.ADM) && (UtilisateurHelper.isRole(utilisateur, Role.RESP_GES) || UtilisateurHelper.isRole(utilisateur, Role.GES))) {
            conventions = conventionJpaRepository.getConventionEnAttenteGestionnaire(appConfigService.getAnneeUnivLibelle(annee), UtilisateurHelper.getIdentifiantsPersonnel(utilisateur));
        } else if (UtilisateurHelper.isRole(utilisateur, Role.ENS)) {
            conventions = conventionJpaRepository.getConventionEnAttenteEnseignant(appConfigService.getAnneeUnivLibelle(annee), utilisateur.getUid());
            isEnseignant = true;
        } else {
            conventions = conventionJpaRepository.getConventionEnAttenteGestionnaire(appConfigService.getAnneeUnivLibelle(annee));
        }
        int count = 0;
        for (Convention convention : conventions) {
            CentreGestion centreGestion = convention.getCentreGestion();
            if (centreGestion != null) {
                boolean enAttenteValidation = true;
                // En fonction de l'ordre de validation, on regarde si l'éventuelle validation précédente est passée
                Integer ordreValidation = isEnseignant ? centreGestion.getValidationPedagogiqueOrdre() : centreGestion.getValidationConventionOrdre();
                if (ordreValidation != null && ordreValidation > 1) { // Il y a une validation précédente
                    if (centreGestion.getValidationPedagogiqueOrdre() != null && centreGestion.getValidationPedagogiqueOrdre() <= (ordreValidation - 1)) {
                        enAttenteValidation = convention.getValidationPedagogique() != null && convention.getValidationPedagogique();
                    }
                    if (centreGestion.getVerificationAdministrativeOrdre() != null && centreGestion.getVerificationAdministrativeOrdre() <= (ordreValidation - 1)) {
                        enAttenteValidation = convention.getVerificationAdministrative() != null && convention.getVerificationAdministrative();
                    }
                    if (centreGestion.getValidationConventionOrdre() != null && centreGestion.getValidationConventionOrdre() <= (ordreValidation - 1)) {
                        enAttenteValidation = convention.getValidationConvention() != null && convention.getValidationConvention();
                    }
                }
                if (enAttenteValidation && convention.isDepasseDelaiValidation()) {
                    count++;
                }
            }

        }
        return count;
    }

    @PatchMapping("/validation-creation/{id}")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.MODIFICATION})
    public Convention validationCreation(@PathVariable("id") int id) {
        Convention convention = conventionJpaRepository.findById(id);

        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        // Pour les étudiants on vérifie que c'est une de ses conventions
        if (UtilisateurHelper.isRole(utilisateur, Role.ETU) && !utilisateur.getUid().equals(convention.getEtudiant().getIdentEtudiant())) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }

        // Contrôle chevauchement de dates
        checkChevauchement(convention,utilisateur);

        // Contrôle des périodes de travail pour horaires irréguliers
        checkPeriodesTravail(convention);

        convention.setValidationCreation(true);
        convention.setDateValidationCreation(new Date());
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);

        if (UtilisateurHelper.isRole(utilisateur, Role.ETU)) {
            ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
            boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isCreationConventionEtudiant();
            boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isCreationConventionEtudiant();
            boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isCreationConventionEtudiant();
            boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isCreationConventionEtudiant();
             mailerService.sendValidationMail(convention, null, utilisateur, TemplateMail.CODE_ETU_CREA_CONVENTION, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire); //ICI : ATTENTION IL Y AVAIT DEJA UN SENDMAILGESTIONNAIRE EN PARAM2 DE LA FONCTION
        } else if (UtilisateurHelper.isRole(utilisateur, Role.GES)) {
            ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
            boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isCreationConventionGestionnaire();
            boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isCreationConventionGestionnaire();
            boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isCreationConventionGestionnaire();
            boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isCreationConventionGestionnaire();
             mailerService.sendValidationMail(convention, null, utilisateur, TemplateMail.CODE_GES_CREA_CONVENTION, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
        }
        return convention;
    }

    @PostMapping("/validation-administrative")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public ResponseEntity<Map<String, String>> validationAdministrativeMultiple(@RequestBody IdsListDto idsListDto) {
        if (UtilisateurHelper.isRole(Objects.requireNonNull(ServiceContext.getUtilisateur()), Role.ENS)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Type de validation inconnu");
        }
        if (idsListDto.getIds().isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La liste est vide");
        }

        List<Integer> idConventionsErreur = new ArrayList<>();
        ConfigAlerteMailDto configAlerteMailDto = appConfigService.getConfigAlerteMail();
        int count = 0;

        for (int id : idsListDto.getIds()) {
            Convention convention = conventionJpaRepository.findById(id);
            if(convention == null){
                throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
            }
            conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
            if (!Boolean.TRUE.equals(convention.getValidationConvention())) {
                boolean validationPedagogiqueRequise =
                        Boolean.TRUE.equals(convention.getCentreGestion().getValidationPedagogique());
                boolean validationPedagogiqueAbsente =
                        !Boolean.TRUE.equals(convention.getValidationPedagogique());

                if (validationPedagogiqueRequise && validationPedagogiqueAbsente) {
                    idConventionsErreur.add(convention.getId());
                } else {
                    validationAdministrative(convention, configAlerteMailDto, ServiceContext.getUtilisateur(), true);
                    conventionService.validationAutoDonnees(convention, ServiceContext.getUtilisateur());
                    count++;
                }
            }
        }

        Map<String, String> response = new HashMap<>();
        if (!idConventionsErreur.isEmpty()) {
            String list = idConventionsErreur.stream().map(String::valueOf).collect(Collectors.joining(", "));
            String message = idConventionsErreur.size() == 1
                    ? "La convention suivante n'a pas pu être validée administrativement car elle n'a pas été validée pédagogiquement : "
                    : "Les conventions suivantes n'ont pas pu être validées administrativement car elles n'ont pas été validées pédagogiquement : ";
            response.put("message", message + list);
        } else {
            response.put("message", count + " convention(s) validée(s)");
        }

        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/valider/{type}")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public Convention validate(@PathVariable("id") int id, @PathVariable("type") String type) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        // Un enseignant sans rôle gestionnaire n'a les droits que sur la validation pédagogique
        if (conventionService.isEnseignantSansGestionnaire(ServiceContext.getUtilisateur()) && !type.equals("validationPedagogique")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Type de validation inconnu");
        }
        switch (type) {
            case "validationPedagogique":
                validationPedagogique(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), true);
                break;
            case "verificationAdministrative":
                verificationAdministrative(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), true);
                break;
            case "validationConvention":
                validationAdministrative(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), true);
                break;
            default:
                throw new AppException(HttpStatus.BAD_REQUEST, "Type de validation inconnu");
        }
        conventionService.validationAutoDonnees(convention, ServiceContext.getUtilisateur());
        return convention;
    }

    @PatchMapping("/{id}/devalider/{type}")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public Convention unvalidate(@PathVariable("id") int id, @PathVariable("type") String type) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        // Un enseignant sans rôle gestionnaire n'a les droits que sur la validation pédagogique
        if (conventionService.isEnseignantSansGestionnaire(ServiceContext.getUtilisateur()) && !type.equals("validationPedagogique")) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Type de validation inconnu");
        }
        switch (type) {
            case "validationPedagogique":
                validationPedagogique(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), false);
                break;
            case "verificationAdministrative":
                verificationAdministrative(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), false);
                break;
            case "validationConvention":
                validationAdministrative(convention, appConfigService.getConfigAlerteMail(), ServiceContext.getUtilisateur(), false);
                break;
            default:
                throw new AppException(HttpStatus.BAD_REQUEST, "Type de validation inconnu");
        }
        convention = conventionJpaRepository.saveAndFlush(convention);
        return convention;
    }

    @GetMapping("/{id}/historique-validations")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public List<HistoriqueValidation> getHistoriqueValidations(@PathVariable("id") int idConvention) {
        Convention convention = conventionJpaRepository.findById(idConvention);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        return historiqueValidationJpaRepository.findByConvention(convention.getId());
    }

    @GetMapping("/{id}/pdf-convention")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<byte[]> getConventionPDF(@PathVariable("id") int id, @RequestParam(name = "isRecap", required = false) Boolean isRecap) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        if (convention.getNomEtabRef() == null || convention.getAdresseEtabRef() == null) {
            CentreGestion centreGestionEtab = centreGestionJpaRepository.getCentreEtablissement();
            // Erreur si le centre de type etablissement est null
            if (centreGestionEtab == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Centre de gestion de type établissement non trouvé");
            }
            convention.setNomEtabRef(centreGestionEtab.getNomCentre());
            convention.setAdresseEtabRef(centreGestionEtab.getAdresseComplete());
            conventionJpaRepository.saveAndFlush(convention);
        }
        ByteArrayOutputStream ou = new ByteArrayOutputStream();
        impressionService.generateConventionAvenantPDF(convention, null, ou, isRecap);

        byte[] pdf = ou.toByteArray();
        return ResponseEntity.ok().body(pdf);
    }

    @GetMapping("/{id}/pdf-avenant")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<byte[]> getAvenantPDF(@PathVariable("id") int id) {
        Avenant avenant = avenantJpaRepository.findById(id);
        if (avenant == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Avenant non trouvée");
        }
        conventionService.canViewEditConvention(avenant.getConvention(), ServiceContext.getUtilisateur());
        ByteArrayOutputStream ou = new ByteArrayOutputStream();
        impressionService.generateConventionAvenantPDF(avenant.getConvention(), avenant, ou, false);

        byte[] pdf = ou.toByteArray();
        return ResponseEntity.ok().body(pdf);
    }

    @DeleteMapping("/brouillon")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.MODIFICATION})
    public void deleteBrouillon() {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        Convention brouillon = conventionJpaRepository.findBrouillon(utilisateur.getLogin());
        if (brouillon != null) {
            conventionJpaRepository.delete(brouillon);
        }
    }

    @DeleteMapping("/{id}")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.MODIFICATION})
    public Convention delete(@PathVariable("id") int id) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        // Pour les étudiants on vérifie que c'est une de ses conventions
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (UtilisateurHelper.isRole(utilisateur, Role.ETU) && !utilisateur.getUid().equals(convention.getEtudiant().getIdentEtudiant())) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        // On n'autorise la suppression d'une convention si elle n'a aucune validation
        boolean hasValidation = convention.getCentreGestion().getValidationConvention() && convention.getValidationConvention();
        if (convention.getCentreGestion().getValidationConvention() && convention.getValidationConvention()) {
            hasValidation = true;
        }
        if (convention.getCentreGestion().getValidationPedagogique() && convention.getValidationPedagogique()) {
            hasValidation = true;
        }
        if (convention.getCentreGestion().getVerificationAdministrative() && convention.getVerificationAdministrative()) {
            hasValidation = true;
        }
        if (hasValidation) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La convention a déjà été validée et ne peut être supprimée");
        }
        conventionJpaRepository.delete(convention);
        return convention;
    }

    @PostMapping("/signature-electronique")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public int envoiSignatureElectroniqueMultiple(@RequestBody IdsListDto idsListDto) {
        // permet d'ajouter l'utilisateur courant comme Expéditeur de la convention
        idsListDto.getIds().forEach(id->{
                    Convention convention = conventionJpaRepository.findById(id).orElse(null);
                    assert convention != null;
                    convention.setLoginEnvoiSignature(Objects.requireNonNull(ServiceContext.getUtilisateur()).getLogin());
                    conventionJpaRepository.save(convention);
                });

        return signatureService.upload(idsListDto, false);
    }

    @PostMapping("/{id}/controle-signature-electronique")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.VALIDATION})
    public ResponseDto controleSignatureElectronique(@PathVariable("id") int id) {
        if (!appConfigService.getConfigGenerale().isSignatureEnabled()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La signature électronique n'est pas configurée");
        }
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        if (signatureProperties.getAppSignatureType() == AppSignatureEnum.DOCAPOSTE && convention.getCentreGestion().getCircuitSignature() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "Le centre de gestion " + convention.getCentreGestion().getNomCentre() + " n'a pas de circuit de signature");
        }
        return conventionService.controleEmailTelephone(convention);
    }

    @PostMapping("/{id}/update-signature-electronique-info")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public Convention updateSignatureElectroniqueInfo(@PathVariable("id") int id) {
        if (!appConfigService.getConfigGenerale().isSignatureEnabled()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La signature électronique n'est pas configurée");
        }
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        signatureService.update(convention);
        convention.setDocumentSigneDisponible(signatureService.isSignedPdfPresent(convention));
        return convention;
    }

    private void setSingleFieldData(Convention convention, ConventionSingleFieldDto conventionSingleFieldDto, Utilisateur utilisateur) {
        if (!conventionService.isConventionModifiable(convention, utilisateur)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "La convention n'est plus modifiable");
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "codeLangueConvention")) {
            LangueConvention langueConvention = langueConventionJpaRepository.findByCode((String) conventionSingleFieldDto.getValue());
            if (langueConvention == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "LangueConvention non trouvé");
            }
            convention.setLangueConvention(langueConvention);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idPays")) {
            Pays pays = paysJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (pays == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Pays non trouvé");
            }
            convention.setPaysConvention(pays);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idTypeConvention")) {
            TypeConvention typeConvention = typeConventionJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (typeConvention == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "TypeConvention non trouvé");
            }
            convention.setTypeConvention(typeConvention);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idTheme")) {
            Theme theme = themeJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (theme == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Theme non trouvé");
            }
            convention.setTheme(theme);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "sujetStage")) {
            convention.setSujetStage((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "competences")) {
            convention.setCompetences((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "fonctionsEtTaches")) {
            convention.setFonctionsEtTaches((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "details")) {
            convention.setDetails((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "dateDebutStage")) {
            Instant instant = Instant.parse((String) conventionSingleFieldDto.getValue());
            convention.setDateDebutStage(java.util.Date.from(instant));
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "dateFinStage")) {
            Instant instant = Instant.parse((String) conventionSingleFieldDto.getValue());
            convention.setDateFinStage(java.util.Date.from(instant));
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "interruptionStage")) {
            convention.setInterruptionStage((Boolean) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "horairesReguliers")) {
            convention.setHorairesReguliers((Boolean) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "nbHeuresHebdo")) {
            convention.setNbHeuresHebdo(conventionSingleFieldDto.getValue().toString());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "nbConges")) {
            convention.setNbConges(conventionSingleFieldDto.getValue().toString());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "dureeExceptionnelle")) {
            convention.setDureeExceptionnelle(conventionSingleFieldDto.getValue().toString());
            if (conventionSingleFieldDto.getDureeExceptionnellePeriode() != null) {
                convention.setDureeExceptionnellePeriode(conventionSingleFieldDto.getDureeExceptionnellePeriode());
            }
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idTempsTravail")) {
            TempsTravail tempsTravail = tempsTravailJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (tempsTravail == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "TempsTravail non trouvé");
            }
            convention.setTempsTravail(tempsTravail);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "commentaireDureeTravail")) {
            convention.setCommentaireDureeTravail((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "gratificationStage")) {
            convention.setGratificationStage((Boolean) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "montantGratification")) {
            convention.setMontantGratification((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idUniteGratification")) {
            UniteGratification uniteGratification = uniteGratificationJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (uniteGratification == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "UniteGratification non trouvé");
            }
            convention.setUniteGratification(uniteGratification);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idUniteDuree")) {
            UniteDuree uniteDuree = uniteDureeJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (uniteDuree == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "UniteDuree non trouvé");
            }
            convention.setUniteDureeGratification(uniteDuree);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idDevise")) {
            Devise devise = deviseJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (devise == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Devise non trouvé");
            }
            convention.setDevise(devise);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idModeVersGratification")) {
            ModeVersGratification modeVersGratification = modeVersGratificationJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (modeVersGratification == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "ModeVersGratification non trouvé");
            }
            convention.setModeVersGratification(modeVersGratification);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idOrigineStage")) {
            OrigineStage origineStage = origineStageJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (origineStage == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "OrigineStage non trouvé");
            }
            convention.setOrigineStage(origineStage);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idNatureTravail")) {
            NatureTravail natureTravail = natureTravailJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (natureTravail == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "NatureTravail non trouvé");
            }
            convention.setNatureTravail(natureTravail);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idModeValidationStage")) {
            ModeValidationStage modeValidationStage = modeValidationStageJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (modeValidationStage == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "ModeValidationStage non trouvé");
            }
            convention.setModeValidationStage(modeValidationStage);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "modeEncadreSuivi")) {
            convention.setModeEncadreSuivi((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "avantagesNature")) {
            convention.setAvantagesNature((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "travailNuitFerie")) {
            convention.setTravailNuitFerie((String) conventionSingleFieldDto.getValue());
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "confidentiel")) {
            convention.setConfidentiel((Boolean) conventionSingleFieldDto.getValue());
        }

        if (Objects.equals(conventionSingleFieldDto.getField(), "idStructure")) {
            int oldIdStructure = convention.getStructure() != null ? convention.getStructure().getId() : 0;
            Structure structure = structureJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (structure == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Structure non trouvé");
            }
            convention.setStructure(structure);
            //Cascade structure change to relevant fields
            if (oldIdStructure != structure.getId()) {
                convention.setService(null);
                convention.setContact(null);
                convention.setSignataire(null);
            }
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idService")) {
            int oldIdService = convention.getService() != null ? convention.getService().getId() : 0;
            Service service = serviceJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (service == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Service non trouvé");
            }
            convention.setService(service);
            //Cascade service change to relevant fields
            if (oldIdService != service.getId()) {
                convention.setContact(null);
                convention.setSignataire(null);
            }
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idContact")) {
            Contact contact = contactJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (contact == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Contact non trouvé");
            }
            convention.setContact(contact);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idEnseignant")) {
            Enseignant enseignant = enseignantJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (enseignant == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Enseignant non trouvé");
            }
            convention.setEnseignant(enseignant);
        }
        if (Objects.equals(conventionSingleFieldDto.getField(), "idSignataire")) {
            Contact signataire = contactJpaRepository.findById((int) conventionSingleFieldDto.getValue());
            if (signataire == null) {
                throw new AppException(HttpStatus.NOT_FOUND, "Signataire non trouvé");
            }
            convention.setSignataire(signataire);
        }

        // Contrôle chevauchement de dates
        checkChevauchement(convention,utilisateur);

    }

    @PostMapping("/{id}/controle-chevauchement")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.MODIFICATION})
    public boolean isChevauchement(@PathVariable("id") int id, @RequestBody DateStageDto dateStageDto) {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (!UtilisateurHelper.isRole(utilisateur, Role.ETU)) {
            return false;
        }
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        // Pour les étudiants on vérifie que c'est une de ses conventions
        if (UtilisateurHelper.isRole(utilisateur, Role.ETU) && !utilisateur.getUid().equals(convention.getEtudiant().getIdentEtudiant())) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());

        // Contrôle chevauchement de dates
        return dateStageDto.getDateDebut() != null
                && dateStageDto.getDateFin() != null
                && !conventionJpaRepository.findDatesChevauchent(
                        convention.getEtudiant().getIdentEtudiant(),
                        convention.getId(),
                        dateStageDto.getDateDebut(),
                        dateStageDto.getDateFin()
                ).isEmpty();
    }

    private void validationPedagogique(Convention convention, ConfigAlerteMailDto configAlerteMailDto, Utilisateur utilisateurContext, boolean valider) {
        boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isValidationPedagogiqueConvention();
        boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isValidationPedagogiqueConvention();
        boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isValidationPedagogiqueConvention();
        boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isValidationPedagogiqueConvention();

        HistoriqueValidation historique = new HistoriqueValidation();
        historique.setValeurAvant(convention.getValidationPedagogique());
        historique.setLogin(utilisateurContext.getLogin());
        historique.setType("validationPedagogique");
        historique.setConvention(convention);

        convention.setValidationPedagogique(valider);
        if (valider) {
            convention.setLoginValidation(utilisateurContext.getLogin());
        }
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);

        historique.setValeurApres(valider);
        historiqueValidationJpaRepository.saveAndFlush(historique);

         mailerService.sendValidationMail(convention, null, utilisateurContext, valider ? TemplateMail.CODE_CONVENTION_VALID_PEDAGOGIQUE : TemplateMail.CODE_CONVENTION_DEVALID_PEDAGOGIQUE, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
    }

    private void verificationAdministrative(Convention convention, ConfigAlerteMailDto configAlerteMailDto, Utilisateur utilisateurContext, boolean valider) {
        boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isVerificationAdministrativeConvention();
        boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isVerificationAdministrativeConvention();
        boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isVerificationAdministrativeConvention();
        boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isVerificationAdministrativeConvention();

        HistoriqueValidation historique = new HistoriqueValidation();
        historique.setValeurAvant(convention.getVerificationAdministrative());
        historique.setLogin(utilisateurContext.getLogin());
        historique.setType("verificationAdministrative");
        historique.setConvention(convention);

        convention.setVerificationAdministrative(valider);
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);

        historique.setValeurApres(valider);
        historiqueValidationJpaRepository.saveAndFlush(historique);
         mailerService.sendValidationMail(convention, null, utilisateurContext, valider ? TemplateMail.CODE_CONVENTION_VERIF_ADMINISTRATIVE : TemplateMail.CODE_CONVENTION_DEVERIF_ADMINISTRATIVE, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
    }

    private void validationAdministrative(Convention convention, ConfigAlerteMailDto configAlerteMailDto, Utilisateur utilisateurContext, boolean valider) {
        boolean sendMailEtudiant = configAlerteMailDto.getAlerteEtudiant().isValidationAdministrativeConvention();
        boolean sendMailEnseignant = configAlerteMailDto.getAlerteEnseignant().isValidationAdministrativeConvention();
        boolean sendMailGestionnaire = configAlerteMailDto.getAlerteGestionnaire().isValidationAdministrativeConvention();
        boolean sendMailRespGestionnaire = configAlerteMailDto.getAlerteRespGestionnaire().isValidationAdministrativeConvention();

        HistoriqueValidation historique = new HistoriqueValidation();
        historique.setValeurAvant(convention.getValidationConvention());
        historique.setLogin(utilisateurContext.getLogin());
        historique.setType("validationConvention");
        historique.setConvention(convention);

        convention.setValidationConvention(valider);
        if (valider) {
            convention.setLoginValidation(utilisateurContext.getLogin());
        }
        convention.setValeurNomenclature();
        convention = conventionJpaRepository.saveAndFlush(convention);

        historique.setValeurApres(valider);
        historiqueValidationJpaRepository.saveAndFlush(historique);
         mailerService.sendValidationMail(convention, null, utilisateurContext, valider ? TemplateMail.CODE_CONVENTION_VALID_ADMINISTRATIVE : TemplateMail.CODE_CONVENTION_DEVALID_ADMINISTRATIVE, sendMailEtudiant, sendMailEnseignant, sendMailGestionnaire, sendMailRespGestionnaire);
    }

    private String addUserContextFilter(String filters) {
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (!UtilisateurHelper.isRole(utilisateur, Role.ADM)) {
            JSONObject jsonFilters = new JSONObject(filters);
            if (UtilisateurHelper.isRole(utilisateur, Role.RESP_GES) || UtilisateurHelper.isRole(utilisateur, Role.GES)) {
                // Même règle que les autres écrans : rattachement au personnel du centre par l'uid
                // (repli sur le login s'il n'est pas renseigné), sans tenir compte de la casse.
                jsonFilters.put("centreGestion.personnels",
                        filtreSpecifique(new JSONArray(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur))));
            } else if (UtilisateurHelper.isRole(utilisateur, Role.ENS)) {
                jsonFilters.put("enseignant.uidEnseignant", filtreSpecifique(utilisateur.getUid()));
            } else if (UtilisateurHelper.isRole(utilisateur, Role.ETU)) {
                jsonFilters.put("etudiant.identEtudiant", filtreSpecifique(utilisateur.getUid()));
            }

            filters = jsonFilters.toString();
        }
        return filters;
    }

    private JSONObject filtreSpecifique(Object valeur) {
        JSONObject filtre = new JSONObject();
        filtre.put("type", "text");
        filtre.put("value", valeur == null ? JSONObject.NULL : valeur);
        filtre.put("specific", true);
        return filtre;
    }

    @GetMapping("/{id}/download-signed-doc")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<byte[]> downloadDoc(@PathVariable("id") int id) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        MetadataDto metadataDto = signatureService.getPublicMetadata(convention);
        String filePath = signatureService.getSignatureFilePath(metadataDto.getTitle());
        if (Files.exists(Paths.get(filePath))) {
            try {
                return ResponseEntity.ok().body(FileUtils.readFileToByteArray(new File(filePath)));
            } catch (IOException e) {
                logger.error("Erreur lors de la lecture du fichier", e);
                throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur sur le téléchargement du fichier");
            }
        } else {
            throw new AppException(HttpStatus.NOT_FOUND, "Fichier non trouvé");
        }
    }

    @PostMapping("/{id}/periodes")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.CREATION,DroitEnum.MODIFICATION})
    public Convention updatePeriodes(@PathVariable("id") int id, @RequestBody PeriodesDto periodes) {
        Convention convention = conventionJpaRepository.findById(id);
        if (convention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        conventionService.canViewEditConvention(convention, ServiceContext.getUtilisateur());
        convention.setDureeExceptionnellePeriode(periodes.getPeriodes());
        convention = conventionJpaRepository.saveAndFlush(convention);
        return convention;
    }

    //********************************************************************************
    // Changement de l'enseignant référent d'une convention et notification par mail
    //********************************************************************************

    @PutMapping("/{id}/change-enseignant-referent")
    @Secure(fonctions = {AppFonctionEnum.CONVENTION}, droits = {DroitEnum.MODIFICATION})
    public Convention changeEnseignantReferent(@PathVariable("id") int id, @RequestBody Map<String, Integer> body) {
        Enseignant enseignant = enseignantJpaRepository.findById(body.get("idEnseignant")).orElse(null);
        if (enseignant == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Enseignant non trouvé");
        }
        Convention convention = conventionJpaRepository.findById(id);
        // Pour les étudiants on vérifie que c'est une de ses conventions
        Utilisateur utilisateur = ServiceContext.getUtilisateur();
        if (convention == null || (UtilisateurHelper.isRole(Objects.requireNonNull(utilisateur), Role.ETU) && !utilisateur.getUid().equals(convention.getEtudiant().getIdentEtudiant()))) {
            throw new AppException(HttpStatus.NOT_FOUND, "Convention non trouvée");
        }
        convention.setEnseignant(enseignant);
        conventionJpaRepository.saveAndFlush(convention);

        if (convention.isValidationCreation()) {
            // Envoi de l'alerte de changement d'enseignant référent aux gestionnaires
            List<PersonnelCentreGestion> personnels = convention.getCentreGestion().getPersonnels();
            assert personnels != null;
            for (PersonnelCentreGestion personnel : personnels) {
                if (mailerService.isAlerteActif(personnel, "CHANGEMENT_ENS")) {
                    mailerService.sendAlerteValidation(personnel.getMail(), convention, null, utilisateur, "CHANGEMENT_ENS");
                }
            }

            // Envoi de l'alerte de changement d'enseignant référent à l'enseignant
            if(appConfigService.getConfigAlerteMail().getAlerteEnseignant().isChangementEnseignant()){
                mailerService.sendAlerteValidation(enseignant.getMail(), convention, null, utilisateur, "CHANGEMENT_ENS");
            }

            // Envoi de l'alerte de changement d'enseignant référent à l'étudiant
            if(appConfigService.getConfigAlerteMail().getAlerteEtudiant().isChangementEnseignant()){
                mailerService.sendAlerteValidation(convention.getEtudiant().getMail(), convention, null, utilisateur, "CHANGEMENT_ENS");
            }
        }

        return convention;
    }

    /**
     * Génération d'un aperçu PDF d'une convention avec des données fictives,
     * utile pour le recadrage/positionnement du logo.
     * @return PDF en byte[] (Content-Type: application/pdf)
     */
    @GetMapping("/preview-pdf/centre-gestion/{id}")
    @Secure(fonctions = {AppFonctionEnum.PARAM_CENTRE}, droits = {DroitEnum.LECTURE})
    public ResponseEntity<byte[]> generateConventionPreview(@PathVariable("id") int idCentreGestion, @RequestParam(name = "templateId") Integer templateId) {

        ByteArrayOutputStream ou = new ByteArrayOutputStream();
        impressionService.generatePreviewPDF(idCentreGestion, ou, templateId);


        byte[] pdf = ou.toByteArray();
        return ResponseEntity.ok().body(pdf);
    }

    /**
     * Contrôle de chevauchement de dates pour une convention donnée, en excluant la convention elle-même.
     * Lance une AppException si un chevauchement est détecté, sinon ne fait rien.
     *
     * @param convention la convention pour laquelle vérifier le chevauchement
     * @param utilisateur l'utilisateur pour lequel vérifier le chevauchement (doit être un étudiant)
     */
    private void checkChevauchement(Convention convention, Utilisateur utilisateur) {
        if (UtilisateurHelper.isRole(utilisateur, Role.ETU)
                && !convention.getCentreGestion().isAutoriserChevauchement()
                && convention.getDateDebutStage() != null
                && convention.getDateFinStage() != null
                && !conventionJpaRepository.findDatesChevauchent(
                convention.getEtudiant().getIdentEtudiant(),
                convention.getId(),
                convention.getDateDebutStage(),
                convention.getDateFinStage()
        ).isEmpty()) {
            throw new AppException(
                    HttpStatus.BAD_REQUEST,
                    "Les dates de début et fin de stage se chevauchent avec une de vos conventions"
            );
        }
    }

    private void checkPeriodesTravail(Convention convention) {
        if (Boolean.FALSE.equals(convention.getHorairesReguliers())) {
            List<PeriodeStage> periodes = periodeStageJpaRepository.findByConvention(convention);
            if (periodes == null || periodes.isEmpty()) {
                throw new AppException(
                        HttpStatus.BAD_REQUEST,
                        "Au moins une période de travail est requise pour les horaires irréguliers"
                );
            }
        }
    }

}
