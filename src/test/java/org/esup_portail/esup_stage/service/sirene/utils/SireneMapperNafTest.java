package org.esup_portail.esup_stage.service.sirene.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.esup_portail.esup_stage.model.NafN5;
import org.esup_portail.esup_stage.model.Structure;
import org.esup_portail.esup_stage.repository.EffectifJpaRepository;
import org.esup_portail.esup_stage.repository.NafN5JpaRepository;
import org.esup_portail.esup_stage.repository.PaysJpaRepository;
import org.esup_portail.esup_stage.repository.StatutJuridiqueJpaRepository;
import org.esup_portail.esup_stage.repository.TypeStructureJpaRepository;
import org.esup_portail.esup_stage.service.sirene.model.SirenResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Lecture du code NAF 2025 avant et après la bascule de l'API Sirene (5 et 6 janvier 2027) :
 * - avant : champs temporaires activitePrincipaleNAF25*
 * - après : champs habituels, nomenclature "NAF25"
 */
class SireneMapperNafTest {

    private static final String AVANT = """
            {"siret":"1","activitePrincipaleNAF25Etablissement":"62.10Y",
             "uniteLegale":{"activitePrincipaleUniteLegale":"62.01Z","nomenclatureActivitePrincipaleUniteLegale":"NAFRev2",
                            "activitePrincipaleNAF25UniteLegale":"62.10Y"},
             "periodesEtablissement":[{"dateFin":null,"activitePrincipaleEtablissement":"62.01Z",
                                       "nomenclatureActivitePrincipaleEtablissement":"NAFRev2"}]}""";

    private static final String APRES = """
            {"siret":"1",
             "uniteLegale":{"activitePrincipaleUniteLegale":"70.10Y","nomenclatureActivitePrincipaleUniteLegale":"NAF25"},
             "periodesEtablissement":[{"dateFin":null,"activitePrincipaleEtablissement":"62.10Y",
                                       "nomenclatureActivitePrincipaleEtablissement":"NAF25"},
                                      {"dateFin":"2026-12-31","activitePrincipaleEtablissement":"62.01Z",
                                       "nomenclatureActivitePrincipaleEtablissement":"NAFRev2"}]}""";

    private static final String APRES_UNITE_LEGALE_SEULE = """
            {"siret":"1","uniteLegale":{"activitePrincipaleUniteLegale":"70.10Y",
                                        "nomenclatureActivitePrincipaleUniteLegale":"NAF25"}}""";

    private static final String ANCIENNE_NOMENCLATURE = """
            {"siret":"1","uniteLegale":{"activitePrincipaleUniteLegale":"62.01Z",
                                        "nomenclatureActivitePrincipaleUniteLegale":"NAFRev2"},
             "periodesEtablissement":[{"dateFin":null,"activitePrincipaleEtablissement":"62.01Z",
                                       "nomenclatureActivitePrincipaleEtablissement":"NAFRev2"}]}""";

    private final NafN5JpaRepository nafN5JpaRepository = mock(NafN5JpaRepository.class);
    private final SireneMapper mapper = new SireneMapper();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(mapper, "nafN5JpaRepository", nafN5JpaRepository);
        ReflectionTestUtils.setField(mapper, "statutJuridiqueJpaRepository", mock(StatutJuridiqueJpaRepository.class));
        ReflectionTestUtils.setField(mapper, "paysJpaRepository", mock(PaysJpaRepository.class));
        ReflectionTestUtils.setField(mapper, "typeStructureJpaRepository", mock(TypeStructureJpaRepository.class));
        ReflectionTestUtils.setField(mapper, "effectifJpaRepository", mock(EffectifJpaRepository.class));
        for (String code : new String[]{"62.10Y", "70.10Y", "62.01Z"}) {
            NafN5 naf = new NafN5();
            naf.setCode(code);
            naf.setLibelle("Libellé " + code);
            when(nafN5JpaRepository.findByCode(code)).thenReturn(naf);
        }
    }

    @Test
    void litLesChampsTemporairesAvantLaBascule() {
        assertThat(creer(AVANT).getNafN5().getCode()).isEqualTo("62.10Y");
        assertThat(mettreAJour(AVANT).getNafN5().getCode()).isEqualTo("62.10Y");
    }

    @Test
    void litLaPeriodeCouranteApresLaBascule() {
        Structure structure = creer(APRES);
        assertThat(structure.getNafN5().getCode()).isEqualTo("62.10Y");
        assertThat(structure.getActivitePrincipale()).isEqualTo("Libellé 62.10Y");
        assertThat(mettreAJour(APRES).getNafN5().getCode()).isEqualTo("62.10Y");
    }

    @Test
    void utiliseLUniteLegaleSiLEtablissementNARien() {
        assertThat(creer(APRES_UNITE_LEGALE_SEULE).getNafN5().getCode()).isEqualTo("70.10Y");
    }

    @Test
    void ignoreUnCodeDeLAncienneNomenclature() {
        assertThat(creer(ANCIENNE_NOMENCLATURE).getNafN5()).isNull();
        assertThat(mettreAJour(ANCIENNE_NOMENCLATURE).getNafN5()).isNull();
    }

    private Structure creer(String json) {
        return mapper.toStructure(lire(json));
    }

    private Structure mettreAJour(String json) {
        SirenResponse reponse = new SirenResponse();
        ReflectionTestUtils.setField(reponse, "etablissement", lire(json));
        return mapper.updateStructure(reponse, new Structure());
    }

    private SirenResponse.EtablissementSiren lire(String json) {
        try {
            return new ObjectMapper().readValue(json, SirenResponse.EtablissementSiren.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
