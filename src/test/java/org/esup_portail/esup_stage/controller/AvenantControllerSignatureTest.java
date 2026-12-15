package org.esup_portail.esup_stage.controller;

import org.esup_portail.esup_stage.dto.AvenantResponseDto;
import org.esup_portail.esup_stage.dto.IdsListDto;
import org.esup_portail.esup_stage.exception.AppException;
import org.esup_portail.esup_stage.model.Avenant;
import org.esup_portail.esup_stage.model.Role;
import org.esup_portail.esup_stage.model.Utilisateur;
import org.esup_portail.esup_stage.repository.AvenantJpaRepository;
import org.esup_portail.esup_stage.security.userdetails.CasUserDetailsImpl;
import org.esup_portail.esup_stage.service.signature.SignatureService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AvenantControllerSignatureTest {

    @InjectMocks
    AvenantController avenantController;

    @Mock
    AvenantJpaRepository avenantJpaRepository;

    @Mock
    SignatureService signatureService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void cancelValidation_refuseeQuandLaSignatureEstTerminee() {
        Avenant avenant = avenantSigne(3);
        when(avenantJpaRepository.findById(3)).thenReturn(avenant);

        AppException exception = assertThrows(AppException.class,
                () -> avenantController.cancelValidation(3));

        assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).contains("signé");
        assertThat(avenant.isValidationAvenant()).isTrue();
    }

    @Test
    void cancelValidation_autoriseeQuandLaSignatureNEstPasTerminee() {
        // Avenant déjà envoyé mais pas encore signé : la dévalidation doit rester possible
        Avenant avenant = new Avenant();
        avenant.setId(4);
        avenant.setValidationAvenant(true);
        avenant.setDateValidation(new Date());
        avenant.setDateEnvoiSignature(new Date());
        avenant.setDocumentId("DOC-4");
        when(avenantJpaRepository.findById(4)).thenReturn(avenant);
        when(avenantJpaRepository.saveAndFlush(any(Avenant.class))).thenAnswer(inv -> inv.getArgument(0));

        AvenantResponseDto response = avenantController.cancelValidation(4);

        assertThat(response.isValidationAvenant()).isFalse();
        assertThat(response.getDateValidation()).isNull();
    }

    @Test
    void envoiSignatureElectroniqueMultiple_transmetLeLoginDeLUtilisateurCourant() {
        connecte(utilisateur("gestionnaire1"));
        IdsListDto ids = new IdsListDto();
        ids.setIds(List.of(12));
        when(signatureService.upload(ids, true, "gestionnaire1")).thenReturn(1);

        int count = avenantController.envoiSignatureElectroniqueMultiple(ids);

        assertThat(count).isEqualTo(1);
        verify(signatureService).upload(ids, true, "gestionnaire1");
    }

    private Avenant avenantSigne(int id) {
        Avenant avenant = new Avenant();
        avenant.setId(id);
        avenant.setValidationAvenant(true);
        avenant.setDateDepotEtudiant(new Date());
        avenant.setDateSignatureEtudiant(new Date());
        avenant.setDateDepotEnseignant(new Date());
        avenant.setDateSignatureEnseignant(new Date());
        avenant.setDateDepotTuteur(new Date());
        avenant.setDateSignatureTuteur(new Date());
        avenant.setDateDepotSignataire(new Date());
        avenant.setDateSignatureSignataire(new Date());
        avenant.setDateDepotViseur(new Date());
        avenant.setDateSignatureViseur(new Date());
        return avenant;
    }

    private void connecte(Utilisateur utilisateur) {
        CasUserDetailsImpl userDetails = new CasUserDetailsImpl(utilisateur, List.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userDetails, null, List.of())
        );
    }

    private Utilisateur utilisateur(String... roleCodes) {
        Utilisateur utilisateur = new Utilisateur();
        utilisateur.setUid("user1");
        utilisateur.setLogin("gestionnaire1");
        utilisateur.setRoles(Arrays.stream(roleCodes).map(code -> {
            Role role = new Role();
            role.setCode(code);
            return role;
        }).toList());
        return utilisateur;
    }
}
