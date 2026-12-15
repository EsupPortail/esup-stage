import { of } from 'rxjs';

import { SignatureElectroniqueViewComponent } from './signature-electronique-view.component';

describe('SignatureElectroniqueViewComponent', () => {
  let component: SignatureElectroniqueViewComponent;
  let avenantService: jasmine.SpyObj<any>;
  let userService: jasmine.SpyObj<any>;

  beforeEach(() => {
    avenantService = jasmine.createSpyObj('AvenantService', [
      'updateSignatureInfo',
      'downloadSignedDoc',
    ]);
    userService = jasmine.createSpyObj('UserService', [
      'getPersonneByLogin',
      'findOneByLogin',
    ]);
    userService.getPersonneByLogin.and.returnValue(
      of({ nom: 'Dupont', prenom: 'Jean' }),
    );
    userService.findOneByLogin.and.returnValue(
      of({ nom: 'Dupont', prenom: 'Jean' }),
    );

    component = new SignatureElectroniqueViewComponent(
      avenantService,
      userService,
    );
    component.profils = [];
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it("affiche « Envoyé par » via l'endpoint accessible à tous les rôles de gestion", () => {
    component.avenant = { id: 1, loginEnvoiSignature: 'jdupont' };

    component.ngOnInit();

    expect(userService.getPersonneByLogin).toHaveBeenCalledWith('jdupont');
    expect(userService.findOneByLogin).not.toHaveBeenCalled();
    expect(component.NomPrenomEnvoiSignature).toBe('Dupont Jean');
  });

  it("n'interroge pas l'API quand l'avenant n'a pas de login d'envoi", () => {
    component.avenant = { id: 1, loginEnvoiSignature: null };

    component.ngOnInit();

    expect(userService.getPersonneByLogin).not.toHaveBeenCalled();
    expect(userService.findOneByLogin).not.toHaveBeenCalled();
    expect(component.NomPrenomEnvoiSignature).toBeUndefined();
  });

  it('reste silencieux si la personne est inconnue ou sans nom/prénom', () => {
    userService.getPersonneByLogin.and.returnValue(
      of({ nom: null, prenom: null }),
    );
    component.avenant = { id: 1, loginEnvoiSignature: 'jdupont' };

    component.ngOnInit();

    expect(component.NomPrenomEnvoiSignature).toBe('');
  });
});
