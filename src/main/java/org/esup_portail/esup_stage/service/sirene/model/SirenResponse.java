package org.esup_portail.esup_stage.service.sirene.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
@Data
public class SirenResponse {

    @JsonProperty("etablissements")
    private List<EtablissementSiren> etablissements;

    @JsonProperty("etablissement")
    private EtablissementSiren etablissement;

    @JsonProperty("header")
    private Header header;

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Data
    public static class Header {
        @JsonProperty("total")
        private Integer total;
    }


    @JsonIgnoreProperties(ignoreUnknown = true)
    @Data
    public static class EtablissementSiren {

        @JsonProperty("siren")
        private String siren;

        @JsonProperty("siret")
        private String siret;

        @JsonProperty("denominationUsuelleEtablissement")
        private String denominationUsuelleEtablissement;

        @JsonProperty("uniteLegale")
        private UniteLegale uniteLegale;

        @JsonProperty("adresseEtablissement")
        private AdresseEtablissement adresse;

        @JsonProperty("activitePrincipaleNAF25Etablissement")
        private String naf_n5;

        @JsonProperty("periodesEtablissement")
        private List<PeriodeEtablissement> periodesEtablissement;

        @JsonIgnoreProperties(ignoreUnknown = true)
        @Data
        public static class UniteLegale {

            @JsonProperty("denominationUniteLegale")
            private String denominationUniteLegale;

            @JsonProperty("denominationUsuelle1UniteLegale")
            private String denominationUsuelle1UniteLegale;

            @JsonProperty("categorieJuridiqueUniteLegale")
            private String statutJuridique;

            @JsonProperty("trancheEffectifsUniteLegale")
            private String TrancheEffectifsUniteLegale;

            @JsonProperty("categorieEntreprise")
            private String categorieEntreprise;

            @JsonProperty("activitePrincipaleNAF25UniteLegale")
            private String activitePrincipaleNAF25UniteLegale;

            @JsonProperty("activitePrincipaleUniteLegale")
            private String activitePrincipaleUniteLegale;

            @JsonProperty("nomenclatureActivitePrincipaleUniteLegale")
            private String nomenclatureActivitePrincipaleUniteLegale;

            @JsonProperty("nomUniteLegale")
            private String nomUniteLegale;

            @JsonProperty("prenomUsuelUniteLegale")
            private String prenomUsuelUniteLegale;

            @JsonProperty("sexeUniteLegale")
            private String sexeUniteLegale;

            @JsonProperty("statutDiffusionUniteLegale")
            private String statutDiffusionUniteLegale;

        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        @Data
        public static class AdresseEtablissement {

            @JsonProperty("numeroVoieEtablissement")
            private String numeroVoie;

            @JsonProperty("typeVoieEtablissement")
            private String typeVoie;

            @JsonProperty("libelleVoieEtablissement")
            private String voie;

            @JsonProperty("libelleCommuneEtablissement")
            private String commune;

            @JsonProperty("codePostalEtablissement")
            private String codePostal;

            @JsonProperty("codeCommuneEtablissement")
            private String codeCommune;

            @JsonProperty("libellePaysEtrangerEtablissement")
            private String libellePaysEtrangerEtablissement;

            @JsonProperty("libelleCommuneEtrangerEtablissement")
            private String libelleCommuneEtrangerEtablissement;

            @JsonProperty("complementAdresseEtablissement")
            private String complementAdresseEtablissement;

            @JsonProperty("indiceRepetitionEtablissement")
            private String indiceRepetitionEtablissement;

            @JsonProperty("distributionSpecialeEtablissement")
            private String distributionSpecialeEtablissement;

            @JsonProperty("codeCedexEtablissement")
            private String codeCedexEtablissement;

            @JsonProperty("libelleCedexEtablissement")
            private String libelleCedexEtablissement;

            @JsonProperty("codePaysEtrangerEtablissement")
            private String codePaysEtrangerEtablissement;

        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        @Data
        public static class PeriodeEtablissement {
            @JsonProperty("dateFin")
            private String dateFin;

            @JsonProperty("dateDebut")
            private String dateDebut;

            @JsonProperty("enseigne1Etablissement")
            private String enseigne1Etablissement;

            @JsonProperty("denominationUsuelleEtablissement")
            private String denominationUsuelleEtablissement;

            @JsonProperty("activitePrincipaleEtablissement")
            private String activitePrincipaleEtablissement;

            @JsonProperty("nomenclatureActivitePrincipaleEtablissement")
            private String nomenclatureActivitePrincipaleEtablissement;
        }

    }
}

