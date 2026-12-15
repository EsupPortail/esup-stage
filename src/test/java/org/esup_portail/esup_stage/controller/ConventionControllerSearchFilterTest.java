package org.esup_portail.esup_stage.controller;

import org.esup_portail.esup_stage.model.Role;
import org.esup_portail.esup_stage.model.Utilisateur;
import org.esup_portail.esup_stage.repository.ConventionRepository;
import org.esup_portail.esup_stage.security.userdetails.CasUserDetailsImpl;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Le filtre de périmètre injecté par le serveur dans la liste des conventions doit rattacher
 * le gestionnaire au personnel de ses centres par l'uid (repli login), sans tenir compte de la casse.
 */
@ExtendWith(MockitoExtension.class)
class ConventionControllerSearchFilterTest {

    @InjectMocks
    ConventionController conventionController;

    @Mock
    ConventionRepository conventionRepository;

    @Captor
    ArgumentCaptor<String> filtersCaptor;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void gestionnaireDontLoginEtUidDifferentEstFiltreSurSonUid() throws Exception {
        authentifier("ddupont01", "dupont", Role.GES);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        assertThat(identifiantsInjectes()).containsExactly("dupont", "ddupont01");
    }

    @Test
    void responsableGestionnaireEstFiltreDeLaMemeFacon() throws Exception {
        authentifier("ddupont01", "dupont", Role.RESP_GES);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        assertThat(identifiantsInjectes()).containsExactly("dupont", "ddupont01");
    }

    @Test
    void uidAbsentLeFiltreSeRabatSurLeLogin() throws Exception {
        authentifier("ddupont01", null, Role.GES);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        assertThat(identifiantsInjectes()).containsExactly("ddupont01");
    }

    @Test
    void uidVideLeFiltreSeRabatSurLeLogin() throws Exception {
        authentifier("ddupont01", "   ", Role.GES);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        assertThat(identifiantsInjectes()).containsExactly("ddupont01");
    }

    @Test
    void lesIdentifiantsSontNormalisesEnMinuscules() throws Exception {
        authentifier("DDupont01", "DUPONT", Role.GES);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        assertThat(identifiantsInjectes()).containsExactly("dupont", "ddupont01");
    }

    @Test
    void unAdministrateurNEstPasFiltre() throws Exception {
        authentifier("admin01", "admin01", Role.ADM);
        stubListe();

        conventionController.search(1, 50, "dateDebutStage", "asc", "{}", null);

        JSONObject filtres = filtresInjectes();
        assertThat(filtres.has("centreGestion.personnels")).isFalse();
        assertThat(filtres.has("enseignant.uidEnseignant")).isFalse();
        assertThat(filtres.has("etudiant.identEtudiant")).isFalse();
    }

    private void stubListe() {
        when(conventionRepository.count(anyString())).thenReturn(0L);
        when(conventionRepository.findPaginated(anyInt(), anyInt(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());
    }

    private JSONObject filtresInjectes() throws Exception {
        verify(conventionRepository).count(filtersCaptor.capture());
        return new JSONObject(filtersCaptor.getValue());
    }

    private List<String> identifiantsInjectes() throws Exception {
        JSONArray identifiants = filtresInjectes().getJSONObject("centreGestion.personnels").getJSONArray("value");
        List<String> valeurs = new ArrayList<>();
        for (int i = 0; i < identifiants.length(); i++) {
            valeurs.add(identifiants.getString(i));
        }
        return valeurs;
    }

    private void authentifier(String login, String uid, String... roleCodes) {
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setLogin(login);
        utilisateur.setUid(uid);
        utilisateur.setRoles(Arrays.stream(roleCodes).map(code -> {
            Role role = new Role();
            role.setCode(code);
            return role;
        }).toList());
        CasUserDetailsImpl userDetails = new CasUserDetailsImpl(utilisateur, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userDetails, null, List.of())
        );
    }
}
