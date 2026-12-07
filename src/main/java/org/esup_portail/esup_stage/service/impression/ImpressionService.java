package org.esup_portail.esup_stage.service.impression;

import com.itextpdf.html2pdf.HtmlConverter;
import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.events.PdfDocumentEvent;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Image;
import com.itextpdf.layout.properties.HorizontalAlignment;
import freemarker.template.Configuration;
import freemarker.template.Template;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.esup_portail.esup_stage.config.properties.AppliProperties;
import org.esup_portail.esup_stage.enums.FolderEnum;
import org.esup_portail.esup_stage.enums.TypeSignatureEnum;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.*;
import org.esup_portail.esup_stage.service.FilenameSanitizerService;
import org.esup_portail.esup_stage.repository.CentreGestionJpaRepository;
import org.esup_portail.esup_stage.repository.QuestionEvaluationJpaRepository;
import org.esup_portail.esup_stage.repository.QuestionSupplementaireJpaRepository;
import org.esup_portail.esup_stage.repository.TemplateConventionJpaRepository;
import org.esup_portail.esup_stage.service.AppConfigService;
import org.esup_portail.esup_stage.service.ConventionService;
import org.esup_portail.esup_stage.service.impression.context.ImpressionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.system.ApplicationTemp;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.view.freemarker.FreeMarkerConfigurer;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

@Service
public class ImpressionService {
    private static final Logger logger = LogManager.getLogger(ImpressionService.class);

    private static final String CLASSPATH_FONTS_DIR = "/static/fonts/";

    /** Répertoire filesystem des polices (extrait depuis le classpath si besoin). */
    private volatile String projectFontsDir;

    @Autowired
    TemplateConventionJpaRepository templateConventionJpaRepository;

    @Autowired
    CentreGestionJpaRepository centreGestionJpaRepository;

    @Autowired
    FreeMarkerConfigurer freeMarkerConfigurer;

    @Autowired
    AppliProperties appliProperties;

    @Autowired
    PreviewConventionFactory previewConventionFactory;

    @Autowired
    QuestionSupplementaireJpaRepository questionSupplementaireJpaRepository;

    @Autowired
    QuestionEvaluationJpaRepository questionEvaluationJpaRepository;

    @Autowired
    ConventionService conventionService;

    @Autowired
    AppConfigService appConfigService;

    @Autowired
    FilenameSanitizerService filenameSanitizerService;

    @Autowired
    LibelleImpressionService libelleImpressionService;

    public void generateConventionAvenantPDF(Convention convention, Avenant avenant, ByteArrayOutputStream ou, boolean isRecap) {
        if (convention.getNomenclature() == null) {
            convention.setValeurNomenclature();
        }
        TemplateConvention templateConvention = templateConventionJpaRepository.findByTypeAndLangue(convention.getTypeConvention().getId(), convention.getLangueConvention().getCode());
        if (templateConvention == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template convention " + convention.getTypeConvention().getLibelle() + "-" + convention.getLangueConvention().getCode() + " non trouvé");
        }
        CentreGestion centreEtablissement = centreGestionJpaRepository.getCentreEtablissement();
        List<QuestionSupplementaire> questionSupplementaire = getQuestionsSupplementaires(centreEtablissement);
        List<QuestionEvaluation> questionEvaluations = questionEvaluationJpaRepository.findAll();
        ImpressionContext impressionContext = new ImpressionContext(convention, avenant, centreEtablissement, questionSupplementaire, questionEvaluations);
        impressionContext.setConfig(new ImpressionContext.ConfigContext(appConfigService.getConfigGenerale()));
        impressionContext.setLibelles(libelleImpressionService.getLibelles(convention.getLangueConvention().getCode()));

        try {

            String htmlTexte = avenant != null ? this.getHtmlText(templateConvention.getTexteAvenant(), false, isRecap) : this.getHtmlText(templateConvention.getTexte(), true, isRecap);

            htmlTexte = manageIfElse(htmlTexte);

            Configuration freeMarkerConfig = freeMarkerConfigurer.getConfiguration();
            freeMarkerConfig.setClassicCompatible(true);
            Template template = new Template("template_convention_texte" + templateConvention.getId(), htmlTexte, freeMarkerConfig);
            StringWriter texte = new StringWriter();
            template.process(impressionContext, texte);

            String filename = avenant != null ? "avenant_" + avenant.getId() : "convention_" + convention.getId();
            filename += "_" + convention.getEtudiant().getPrenom() + "_" + convention.getEtudiant().getNom() + ".pdf";

            // récupération du logo du centre gestion
            String logoname;
            Fichier fichier = convention.getCentreGestion().getFichier();
            ImageData imageData = null;

            if (fichier != null) {
                logoname = this.getLogoFilePath(this.getNomFichier(fichier.getId(), fichier.getNom()));
                if (Files.exists(Paths.get(logoname))) {
                    imageData = ImageDataFactory.create(logoname);
                }
            }

            // si le centre de gestion n'a pas de logo ou qu'il n'existe pas physiquement, on prend celui du centre établissement
            if (imageData == null) {
                fichier = centreEtablissement.getFichier();
                if (fichier != null) {
                    logoname = this.getLogoFilePath(this.getNomFichier(fichier.getId(), fichier.getNom()));
                    if (Files.exists(Paths.get(logoname))) {
                        imageData = ImageDataFactory.create(logoname);
                    }
                }
            }

            this.generatePDF(texte.toString(), filename, imageData, ou,false);
        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de la génération du PDF", e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        }
    }

    public void generateFichePDF(String htmlTexte, ByteArrayOutputStream ou) {
        try {
            String filename = "FicheEtudiant.pdf";
            this.generatePDF(htmlTexte, filename, null, ou,false);
        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de la génération du PDF", e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        }
    }

    public void generatePDF(String texte, String filename, ImageData imageData, ByteArrayOutputStream ou, boolean isEvaluation) {
        File tempFilePath = new ApplicationTemp().getDir("templates");
        String safeFilename = filenameSanitizerService.sanitize(filename);
        File tempFile = new File(tempFilePath, "temp_" + safeFilename);
        FileOutputStream fop = null;
        Date dateGeneration = new Date();
        try {
            fop = new FileOutputStream(tempFile);
            HtmlConverter.convertToPdf(texte, fop);
            PdfDocument pdfDoc = new PdfDocument(new PdfReader(tempFile), new PdfWriter(ou));
            FooterPageEvent event = new FooterPageEvent(dateGeneration);
            pdfDoc.addEventHandler(PdfDocumentEvent.END_PAGE, event);
            Document document = new Document(pdfDoc);

            if (imageData != null) {
                Image img = prepareLogoImage(imageData, isEvaluation);
                document.add(img);
            }
            document.close();
        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de la generation du PDF {}", filename, e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        } finally {
            try {
                if (fop != null) {
                    fop.close();
                    boolean deleted = tempFile.delete();
                    if (!deleted) {
                        logger.warn("Le fichier temporaire {} n'a pas pu être supprimé.", tempFile);
                    }
                }
            } catch (IOException e) {
                logger.warn("Impossible de fermer ou supprimer le fichier temporaire du PDF {}", tempFile, e);
            }
        }
    }

    public String getDefaultText(boolean isConvention) {
        String templateName = isConvention ? "/templates/template_default_convention.html" : "/templates/template_default_avenant.html";
        return getDefaultText(templateName);
    }

    public String getDefaultText(String templateName) {
        StringBuilder sb = new StringBuilder();
        String str;
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(this.getClass().getResourceAsStream(templateName)));
            while ((str = in.readLine()) != null) {
                sb.append(str);
            }
            in.close();

            return sb.toString();
        } catch (Exception e) {
            throw new AppException(HttpStatus.NOT_FOUND, "Template par défaut non trouvé");
        }
    }

    public String generateXmlData(Convention convention, TypeSignatureEnum typeSignatureEnum) {
        List<Map<String, String>> otp = new ArrayList<>();
        List<CentreGestionSignataire> signatairesOtp = convention.getCentreGestion().getSignataires().stream().filter(s -> s.getType() == typeSignatureEnum).toList();
        if (signatairesOtp.isEmpty()) {
            return null;
        }
        String firstnameKey = "firstname";
        String lastnameKey = "lastname";
        String phoneNumberKey = "phoneNumber";
        String emailKey = "email";
        for (CentreGestionSignataire signataire : signatairesOtp) {
            switch (signataire.getId().getSignataire()) {
                case etudiant:
                    // Ajout de l'étudiant
                    otp.add(new HashMap<>() {{
                        put(firstnameKey, convention.getEtudiant().getPrenom());
                        put(lastnameKey, convention.getEtudiant().getNom());
                        put(phoneNumberKey, getOtpDataPhoneNumber(convention.getTelPortableEtudiant()));
                        put(emailKey, getOtpDataEmail(convention.getEtudiant().getMail()));
                    }});
                    break;
                case enseignant:
                    // Ajout de l'enseignant référent
                    otp.add(new HashMap<>() {{
                        put(firstnameKey, convention.getEnseignant().getPrenom());
                        put(lastnameKey, convention.getEnseignant().getNom());
                        put(phoneNumberKey, getOtpDataPhoneNumber(convention.getEnseignant().getTel()));
                        put(emailKey, getOtpDataEmail(convention.getEnseignant().getMail()));
                    }});
                    break;
                case tuteur:
                    // Ajout du tuteur pédagogique
                    otp.add(new HashMap<>() {{
                        put(firstnameKey, convention.getContact().getPrenom());
                        put(lastnameKey, convention.getContact().getNom());
                        put(phoneNumberKey, getOtpDataPhoneNumber(convention.getContact().getTel()));
                        put(emailKey, getOtpDataEmail(convention.getContact().getMail()));
                    }});
                    break;
                case signataire:
                    // Ajout du signataire de la convention
                    otp.add(new HashMap<>() {{
                        put(firstnameKey, convention.getSignataire().getPrenom());
                        put(lastnameKey, convention.getSignataire().getNom());
                        put(phoneNumberKey, getOtpDataPhoneNumber(convention.getSignataire().getTel()));
                        put(emailKey, getOtpDataEmail(convention.getSignataire().getMail()));
                    }});
                    break;
                case viseur:
                    // Ajout du directeur du département
                    if(convention.getCentreGestion().getPrenomDelegataireViseur() != null && !convention.getCentreGestion().getPrenomDelegataireViseur().isEmpty()) {
                        otp.add(new HashMap<>() {{
                            put(firstnameKey, convention.getCentreGestion().getPrenomDelegataireViseur());
                            put(lastnameKey, convention.getCentreGestion().getNomDelegataireViseur());
                            put(phoneNumberKey, getOtpDataPhoneNumber(convention.getCentreGestion().getTelephone()));
                            put(emailKey, getOtpDataEmail(convention.getCentreGestion().getMail()));
                        }});
                    }else{
                        otp.add(new HashMap<>() {{
                            put(firstnameKey, convention.getCentreGestion().getPrenomViseur());
                            put(lastnameKey, convention.getCentreGestion().getNomViseur());
                            put(phoneNumberKey, getOtpDataPhoneNumber(convention.getCentreGestion().getTelephone()));
                            put(emailKey, getOtpDataEmail(convention.getCentreGestion().getMail()));
                        }});
                    }
                    break;
                default:
                    break;
            }
        }

        // Construction du xml
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<meta-data-list>");
        if (typeSignatureEnum == TypeSignatureEnum.otp) {
            for (int i = 0; i < otp.size(); ++i) {
                sb.append("<meta-data name=\"OTP_firstname_").append(i).append("\" value=\"").append(xmlValue(otp.get(i).get(firstnameKey))).append("\"/>");
                sb.append("<meta-data name=\"OTP_lastname_").append(i).append("\" value=\"").append(xmlValue(otp.get(i).get(lastnameKey))).append("\"/>");
                sb.append("<meta-data name=\"OTP_phonenumber_").append(i).append("\" value=\"").append(xmlValue(otp.get(i).get(phoneNumberKey))).append("\"/>");
                sb.append("<meta-data name=\"OTP_email_").append(i).append("\" value=\"").append(xmlValue(otp.get(i).get(emailKey))).append("\"/>");
            }
        } else {
            int counter = 1;
            for (String key : Arrays.asList(lastnameKey, firstnameKey, emailKey)) {
                for (Map<String, String> stringStringMap : otp) {
                    sb.append("<meta-data name=\"TEXT").append(String.format("%03d", counter++)).append("\" value=\"").append(xmlValue(stringStringMap.get(key))).append("\"/>");
                }
            }
        }
        sb.append("</meta-data-list>");
        return sb.toString();
    }

    private String getHtmlText(String texte, boolean isConvention, boolean isRecap) {

        if (texte == null) {
            texte = getDefaultText(isConvention);
        }

        String htmlTexte = getDefaultText("/templates/template_style.html");
        htmlTexte = htmlTexte.replace("__project_fonts_dir__", resolveProjectFontsDir());

        if (isRecap) {
            htmlTexte += getDefaultText("/templates/template_recapitulatif.html");
        } else {
            String periodesInterruptionsStage = getDefaultText("/templates/template_convention_periodesInterruptions.html");
            texte = texte.replace("${convention.periodesInterruptions}", periodesInterruptionsStage);

            String horaireIrregulier = getDefaultText("/templates/template_convention_horaireIrregulier.html");
            texte = texte.replace("${convention.horaireIrregulier}", horaireIrregulier);

            String protectionSociale = getDefaultText("/templates/template_convention_protectionSociale.html");
            texte = texte.replace("${convention.protectionSocialeOrganismeAccueil}", protectionSociale);

            // Remplacement ${avenant.motifs} par le template html contenant tous les motifs
            String motifTexte = getDefaultText("/templates/template_avenant_motifs.html");
            texte = texte.replace("${avenant.motifs}", motifTexte);

            // Remplacement ${avenant.contact} par le bon signataire (nom & prénom) si il a ete change
            String avenantContact = getDefaultText("/templates/template_avenant_contact.html");
            texte = texte.replace("${avenant.contact}", avenantContact);

            // Remplacement ${avenant.enseignant} par le bon signataire (nom & prénom) si il a ete change
            String avenantEnseignant = getDefaultText("/templates/template_avenant_enseignant.html");
            texte = texte.replace("${avenant.enseignant}", avenantEnseignant);

            // Style par défaut des tables dans les templates
            htmlTexte += texte;
        }
        // Remplacement de tags et styles générés par l'éditeur qui ne sont pas convertis correctement
        htmlTexte = htmlTexte.replace("<figure", "<div");
        htmlTexte = htmlTexte.replace("</figure>", "</div>");

        return htmlTexte;
    }

    private String getLogoFilePath(String filename) {
        return appliProperties.getDataDir() + FolderEnum.CENTRE_GESTION_LOGOS + "/" + filename;
    }

    private String getNomFichier(int idFichier, String nomFichier) {
        return idFichier + "_" + nomFichier;
    }

    public String getOtpDataPhoneNumber(String phoneNumber) {
        String deliveryAddress = appliProperties.getMailer().getDeliveryAddress();
        if (deliveryAddress != null && !deliveryAddress.isEmpty()  && !deliveryAddress.equals("null")) {
            return "";
        }
        String parsedPhoneNumber = conventionService.parseNumTelMobile(phoneNumber);
        return parsedPhoneNumber != null ? parsedPhoneNumber : "";
    }

    public String getOtpDataEmail(String email) {
        String deliveryAddress = appliProperties.getMailer().getDeliveryAddress();
        if (deliveryAddress != null && !deliveryAddress.isEmpty() && !deliveryAddress.equals("null")) {
            return deliveryAddress;
        }
        return xmlValue(email);
    }

    private String xmlValue(String value) {
        return value != null && !value.equals("null") ? value : "";
    }

    public String manageIfElse(String text) {
        return text.replace("$IF", "<#if")
                .replace("$EQUALS ", "==\"")
                .replace(" $FI", ">")
                .replace("$ELSE", "<#else>")
                .replace("??$", "??>")
                .replace("$ENDIF", "</#if>");

    }

    /**
     * Prépare l'image du logo pour l'ajout dans le PDF.
     *
     * @param imageData les données de l'image
     * @return l'image prête à être ajoutée au document
     */
    private Image prepareLogoImage(ImageData imageData, boolean isEvaluation) {
        Image img = new Image(imageData);

        float maxWidth = 155f;
        float maxHeight = 75f;

        float width = img.getImageWidth();
        float height = img.getImageHeight();

        float widthRatio = maxWidth / width;
        float heightRatio = maxHeight / height;
        float scale = Math.min(1f, Math.min(widthRatio, heightRatio));

        img.scale(scale, scale);

        if (isEvaluation) {
            img.setHorizontalAlignment(HorizontalAlignment.CENTER);
        } else {
            img.setHorizontalAlignment(HorizontalAlignment.LEFT);
        }


        img.setMarginBottom(10f);
        return img;
    }

    /**
     * Generation d'une convention fictive de preview
     */
    public void generatePreviewPDF(Integer idCentreGestion, ByteArrayOutputStream ou, Integer templateId) {
        CentreGestion centreGestion = centreGestionJpaRepository.findById(idCentreGestion).orElse(null);
        if (centreGestion == null) {
            throw new AppException(HttpStatus.NOT_FOUND, "Centre de gestion introuvable");
        }
        try {
            String htmlTexte;
            if (templateId != null) {
                TemplateConvention templateConvention = templateConventionJpaRepository.findById(templateId).orElse(null);
                if (templateConvention == null) {
                    throw new AppException(HttpStatus.NOT_FOUND, "Template de convention introuvable");
                }

                // Récupération du texte du template et application des styles
                htmlTexte = this.getHtmlText(templateConvention.getTexte(), true, false);
                htmlTexte = manageIfElse(htmlTexte);

                // Création d'un contexte fictif pour le preview
                CentreGestion centreEtablissement = centreGestionJpaRepository.getCentreEtablissement();
                ImpressionContext impressionContext = previewConventionFactory.createPreviewContext(centreGestion, centreEtablissement);
                // Les libellés suivent la langue du template prévisualisé, et non celle de la convention fictive
                impressionContext.setLibelles(libelleImpressionService.getLibelles(templateConvention.getLangueConvention() != null ? templateConvention.getLangueConvention().getCode() : null));

                // Traitement du template avec les données fictives
                Configuration freeMarkerConfig = freeMarkerConfigurer.getConfiguration();
                freeMarkerConfig.setClassicCompatible(true);
                Template template = new Template("template_preview_" + templateId, htmlTexte, freeMarkerConfig);
                StringWriter texte = new StringWriter();
                template.process(impressionContext, texte);
                htmlTexte = texte.toString();
            } else {
                try {
                    htmlTexte = getDefaultText("/templates/template_preview.html");
                } catch (AppException e) {
                    htmlTexte = getDefaultText(true);
                }
            }

            ImageData imageData = null;
            Fichier fichier = centreGestion.getFichier();
            if (fichier != null) {
                String logoname = this.getLogoFilePath(this.getNomFichier(fichier.getId(), fichier.getNom()));
                if (Files.exists(Paths.get(logoname))) {
                    imageData = ImageDataFactory.create(logoname);
                }
            }

            if (imageData == null) {
                CentreGestion centreEtablissement = centreGestionJpaRepository.getCentreEtablissement();
                if (centreEtablissement != null) {
                    Fichier fichierEtab = centreEtablissement.getFichier();
                    if (fichierEtab != null) {
                        String logoname = this.getLogoFilePath(this.getNomFichier(fichierEtab.getId(), fichierEtab.getNom()));
                        if (Files.exists(Paths.get(logoname))) {
                            imageData = ImageDataFactory.create(logoname);
                        }
                    }
                }
            }

            this.generatePreviewPDFFirstPage(htmlTexte, "preview_convention.pdf", imageData, ou);

        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de la génération du PDF de preview", e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        }
    }

    private CentreGestion createFictionalCentreGestion() {
        CentreGestion cg = new CentreGestion();
        cg.setId(100);
        cg.setNomCentre("UFR Informatique");
        cg.setCodeUniversite("UNIV-TEST");
        cg.setVoie("1 rue des Universités");
        cg.setAdresse("1 rue des Universités");
        cg.setCodePostal("44000");
        cg.setCommune("Nantes");
        cg.setMail("ufr-info@example.com");
        cg.setTelephone("+33 2 40 00 00 00");
        cg.setNomViseur("Bernard");
        cg.setPrenomViseur("Sophie");
        cg.setQualiteViseur("Responsable pédagogique");
        // Paramètres de validation (pour le calcul conventionValidee dans ImpressionContext)
        cg.setValidationPedagogique(true);
        cg.setValidationConvention(true);
        return cg;
    }

    private CentreGestion createFictionalCentreEtablissement() {
        CentreGestion ce = new CentreGestion();
        ce.setId(101);
        ce.setNomCentre("Université Exemple");
        ce.setCodeUniversite("UNIV-TEST");
        ce.setVoie("10 avenue du Savoir");
        ce.setAdresse("10 avenue du Savoir, 75005 Paris");
        ce.setCodePostal("75005");
        ce.setCommune("Paris");
        ce.setMail("contact@univ.example");
        ce.setTelephone("+33 1 44 00 00 00");
        ce.setNomViseur("Dupuis");
        ce.setPrenomViseur("Claire");
        ce.setQualiteViseur("Présidente");
        ce.setValidationPedagogique(true);
        ce.setValidationConvention(true);
        return ce;
    }

    /**
     * Génère un PDF avec uniquement la première page
     */
    private void generatePreviewPDFFirstPage(String texte, String filename, ImageData imageData, ByteArrayOutputStream ou) {
        File tempFilePath = new ApplicationTemp().getDir("templates");
        String safeFilename = filenameSanitizerService.sanitize(filename);
        File tempFile = new File(tempFilePath, "temp_" + safeFilename);
        FileOutputStream fop = null;
        Date dateGeneration = new Date();

        try {
            fop = new FileOutputStream(tempFile);
            HtmlConverter.convertToPdf(texte, fop);
            fop.close();
            fop = null;

            PdfDocument pdfSource = new PdfDocument(new PdfReader(tempFile));
            PdfDocument pdfDest = new PdfDocument(new PdfWriter(ou));

            pdfSource.copyPagesTo(1, 1, pdfDest);

            FooterPageEvent event = new FooterPageEvent(dateGeneration);
            pdfDest.addEventHandler(PdfDocumentEvent.END_PAGE, event);
            Document document = new Document(pdfDest);

            if (imageData != null) {
                Image img = prepareLogoImage(imageData, false);
                document.add(img);
            }

            pdfSource.close();
            document.close();

        } catch (Exception e) {
            logger.error("Erreur lors de la génération du PDF de preview", e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        } finally {
            try {
                if (fop != null) {
                    fop.close();
                }
                if (tempFile.exists()) {
                    boolean deleted = tempFile.delete();
                    if (!deleted) {
                        logger.warn("Le fichier temporaire {} n'a pas pu être supprimé.", tempFile);
                    }
                }
            } catch (IOException e) {
                logger.error("Erreur lors de la suppression des fichiers temporaires", e);
            }
        }
    }

    /**
     * Génère le pdf de l'évaluation du tuteur de stage
     * @param convention
     * @param avenant
     * @param outputStream
     */
    public void generateEvaluationPDF(Convention convention, Avenant avenant, ByteArrayOutputStream outputStream, Integer typeRole) {
        if (convention.getNomenclature() == null) {
            convention.setValeurNomenclature();
        }
        String templatePath = getTemplatePath(convention, typeRole);

        CentreGestion centreEtablissement = centreGestionJpaRepository.getCentreEtablissement();
        List<QuestionSupplementaire> questionSupplementaire = getQuestionsSupplementaires(centreEtablissement);
        List<QuestionEvaluation> questionEvaluations = questionEvaluationJpaRepository.findAll();
        ImpressionContext impressionContext = new ImpressionContext(convention, avenant, centreEtablissement, questionSupplementaire, questionEvaluations);
        impressionContext.setLibelles(libelleImpressionService.getLibelles(convention.getLangueConvention() != null ? convention.getLangueConvention().getCode() : null));

        try {
            // Récupération du texte HTML directement depuis les fichiers
            String htmlTexte = getDefaultText(templatePath);
            htmlTexte = this.getHtmlText(htmlTexte);

            // Traitement des conditions if/else comme dans generateConventionAvenantPDF
            htmlTexte = manageIfElse(htmlTexte);

            // Configuration FreeMarker
            Configuration freeMarkerConfig = freeMarkerConfigurer.getConfiguration();
            freeMarkerConfig.setClassicCompatible(true);
            String name = "";

            Template template = new Template("template_"+name, htmlTexte, freeMarkerConfig);

            // Remplir le template avec les données
            StringWriter texte = new StringWriter();
            template.process(impressionContext, texte);

            String filename = name + "_" + convention.getEtudiant().getPrenom() + "_" + convention.getEtudiant().getNom() + ".pdf";

            // Récupération du logo du centre gestion (même logique que generateConventionAvenantPDF)
            String logoname;
            Fichier fichier = convention.getCentreGestion().getFichier();
            ImageData imageData = null;

            if (fichier != null) {
                logoname = this.getLogoFilePath(this.getNomFichier(fichier.getId(), fichier.getNom()));
                if (Files.exists(Paths.get(logoname))) {
                    imageData = ImageDataFactory.create(logoname);
                }
            }

            // Si le centre de gestion n'a pas de logo ou qu'il n'existe pas physiquement, on prend celui du centre établissement
            if (imageData == null) {
                fichier = centreEtablissement.getFichier();
                if (fichier != null) {
                    logoname = this.getLogoFilePath(this.getNomFichier(fichier.getId(), fichier.getNom()));
                    if (Files.exists(Paths.get(logoname))) {
                        imageData = ImageDataFactory.create(logoname);
                    }
                }
            }

            // Génération du PDF
            this.generatePDF(texte.toString(), filename, imageData, outputStream,true);

        } catch (Exception e) {
            logger.error("Une erreur est survenue lors de la génération du PDF d'évaluation du tuteur", e);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
        }
    }

    private List<QuestionSupplementaire> getQuestionsSupplementaires(CentreGestion centreGestion) {
        if (centreGestion == null || centreGestion.getFicheEvaluation() == null) {
            logger.warn(
                    "Aucune fiche d'évaluation configurée pour le centre de gestion {}, génération PDF poursuivie sans fiche d'évaluation.",
                    centreGestion != null ? centreGestion.getId() : null
            );
            return Collections.emptyList();
        }
        return questionSupplementaireJpaRepository.findByFicheEvaluation(centreGestion.getFicheEvaluation().getId());
    }

    private static String getTemplatePath(Convention convention, Integer typeRole) {
        String name = switch (typeRole) {
            case 0 -> "evaluation_etu";
            case 1 -> "evaluation_ens";
            case 2 -> "evaluation_tuteur";
            default -> throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Template non trouvée");
        };
        // Récupération du template d'évaluation depuis les fichiers
        String templatePath = "/templates/template_"+name;
        if (convention.getLangueConvention() != null && !convention.getLangueConvention().getCode().equals("fr")) {
            templatePath += "_" + convention.getLangueConvention().getCode();
        }
        templatePath += ".html";
        return templatePath;
    }

    private String getHtmlText(String texte) {
        String htmlTexte = getDefaultText("/templates/template_style.html");
        htmlTexte = htmlTexte.replace("__project_fonts_dir__", resolveProjectFontsDir());

        htmlTexte += texte;

        htmlTexte = htmlTexte.replace("<figure", "<div");
        htmlTexte = htmlTexte.replace("</figure>", "</div>");

        return htmlTexte;
    }

    /**
     * iText ne résout pas le protocole {@code classpath:} ({@code MalformedURLException}).
     * On extrait donc les polices classpath vers {@link ApplicationTemp} (compatible WAR
     * explosé Tomcat et {@code java -jar} / WAR non explosé).
     */
    String resolveProjectFontsDir() {
        String cached = projectFontsDir;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (projectFontsDir != null) {
                return projectFontsDir;
            }
            try {
                File fontsDir = new ApplicationTemp().getDir("fonts");
                try (InputStream listingProbe = this.getClass().getResourceAsStream(CLASSPATH_FONTS_DIR + "arial.ttf")) {
                    if (listingProbe == null) {
                        throw new IllegalStateException("Polices introuvables dans le classpath: " + CLASSPATH_FONTS_DIR);
                    }
                }
                String[] fontFiles = {
                        "arial.ttf", "arialbd.ttf", "arialbi.ttf", "ariali.ttf",
                        "cour.ttf", "courbd.ttf", "courbi.ttf", "couri.ttf",
                        "georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf",
                        "lsi.ttf", "lsib.ttf", "lsibi.ttf", "lsii.ttf",
                        "tahoma.ttf", "tahomabd.ttf", "tahomabi.ttf", "tahomai.ttf",
                        "trebuc.ttf", "trebucbd.ttf", "trebucbi.ttf", "trebucit.ttf",
                        "verdana.ttf", "verdanab.ttf", "verdanai.ttf", "verdanaz.ttf"
                };
                for (String fontFile : fontFiles) {
                    File dest = new File(fontsDir, fontFile);
                    if (dest.exists() && dest.length() > 0) {
                        continue;
                    }
                    try (InputStream in = this.getClass().getResourceAsStream(CLASSPATH_FONTS_DIR + fontFile)) {
                        if (in == null) {
                            logger.warn("Police classpath absente: {}{}", CLASSPATH_FONTS_DIR, fontFile);
                            continue;
                        }
                        Files.copy(in, dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                projectFontsDir = fontsDir.getAbsolutePath() + File.separator;
                return projectFontsDir;
            } catch (IOException e) {
                logger.error("Impossible d'extraire les polices vers ApplicationTemp", e);
                throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur technique");
            }
        }
    }
}
