package org.esup_portail.esup_stage.model.helper;

import org.esup_portail.esup_stage.model.Utilisateur;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UtilisateurHelperTest {

    @Test
    void identifiantsPersonnelContientUidPuisLoginEnMinuscules() {
        Utilisateur utilisateur = utilisateur("dupont", "ddupont01");

        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur))
                .containsExactly("dupont", "ddupont01");
    }

    @Test
    void identifiantsPersonnelSeRabatSurLeLoginSiLUidEstAbsent() {
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur(null, "ddupont01")))
                .containsExactly("ddupont01");
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur("   ", "ddupont01")))
                .containsExactly("ddupont01");
    }

    @Test
    void identifiantsPersonnelNeContientPasDeDoublon() {
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur("dupont", "DUPONT")))
                .containsExactly("dupont");
    }

    @Test
    void identifiantsPersonnelEstVideSansUtilisateurOuSansIdentifiant() {
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(null)).isEmpty();
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur(null, null))).isEmpty();
        assertThat(UtilisateurHelper.getIdentifiantsPersonnel(utilisateur(" ", " "))).isEmpty();
    }

    private Utilisateur utilisateur(String uid, String login) {
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setUid(uid);
        utilisateur.setLogin(login);
        return utilisateur;
    }
}
