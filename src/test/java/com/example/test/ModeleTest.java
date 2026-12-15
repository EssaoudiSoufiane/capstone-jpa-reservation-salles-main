package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests unitaires du modele : aucun EntityManager, aucune base.
 *
 * <p>Ces tests couvrent la logique portee par les entites elles-memes (coherence des
 * relations bidirectionnelles, calcul de duree, detection de chevauchement, egalite) :
 * elle doit etre correcte avant meme de parler de persistance.</p>
 */
class ModeleTest {

    private static LocalDateTime reference() {
        return LocalDateTime.of(2026, 10, 20, 14, 0);
    }

    @Test
    @DisplayName("Une salle expose sa capacite, son batiment et sa description")
    void salle_exposeSesCaracteristiques() {
        Salle salle = new Salle("Salle A", 20, "Batiment A");
        salle.setDescription("Salle de reunion principale");

        assertNotNull(salle, "la salle est creee");
        assertEquals("Salle A", salle.getNom());
        assertEquals(20, salle.getCapacite());
        assertEquals("Batiment A", salle.getBatiment());
        assertEquals("Salle de reunion principale", salle.getDescription());
        assertTrue(salle.getEquipements().isEmpty(), "aucun equipement au depart");
        assertTrue(salle.getReservations().isEmpty(), "aucune reservation au depart");
    }

    @Test
    @DisplayName("Ajouter un equipement met a jour les deux cotes de la relation")
    void salle_ajouterEquipement_maintientLaRelationBidirectionnelle() {
        Salle salle = new Salle("Salle B", 12, "Batiment A");
        Equipement projecteur = new Equipement("Projecteur 4K", "VIDEO");

        salle.ajouterEquipement(projecteur);

        assertTrue(salle.getEquipements().contains(projecteur));
        assertTrue(projecteur.getSalles().contains(salle),
                "le cote inverse doit etre synchronise par la methode metier");
    }

    @Test
    @DisplayName("Ajouter deux fois le meme equipement ne cree pas de doublon")
    void salle_ajouterEquipement_estIdempotent() {
        Salle salle = new Salle("Salle C", 8, "Batiment A");
        Equipement tableau = new Equipement("Tableau blanc", "MOBILIER");

        salle.ajouterEquipement(tableau);
        salle.ajouterEquipement(tableau);

        assertEquals(1, salle.getEquipements().size());
        assertEquals(1, tableau.getSalles().size());
    }

    @Test
    @DisplayName("Retirer un equipement nettoie les deux cotes de la relation")
    void salle_retirerEquipement_maintientLaRelationBidirectionnelle() {
        Salle salle = new Salle("Salle D", 10, "Batiment A");
        Equipement tableau = new Equipement("Tableau blanc", "MOBILIER");
        salle.ajouterEquipement(tableau);

        salle.retirerEquipement(tableau);

        assertFalse(salle.getEquipements().contains(tableau));
        assertFalse(tableau.getSalles().contains(salle));
    }

    @Test
    @DisplayName("Un utilisateur valide son email et son telephone a la construction")
    void utilisateur_valideSesCoordonnees() {
        Utilisateur utilisateur = new Utilisateur("Alice Dupont", "alice.dupont@example.com",
                "0612345678");

        assertEquals("Alice Dupont", utilisateur.getNom());
        assertEquals("alice.dupont@example.com", utilisateur.getEmail());
        assertEquals("0612345678", utilisateur.getTelephone());
        assertEquals(0, utilisateur.getVersion(), "une entite non persistee est en version 0");
        assertTrue(utilisateur.getReservations().isEmpty());
    }

    @Test
    @DisplayName("Le constructeur a deux arguments laisse le telephone a null")
    void utilisateur_constructeurCourt_neRenseignePasLeTelephone() {
        Utilisateur utilisateur = new Utilisateur("Bruno Leroy", "bruno.leroy@example.com");

        assertEquals("Bruno Leroy", utilisateur.getNom());
        assertEquals(null, utilisateur.getTelephone());
    }

    @Test
    @DisplayName("Ajouter une reservation met a jour les deux cotes de la relation")
    void utilisateur_ajouterReservation_maintientLaRelationBidirectionnelle() {
        Utilisateur utilisateur = new Utilisateur("Alice Dupont", "alice.dupont@example.com");
        Salle salle = new Salle("Salle A", 20, "Batiment A");
        Reservation reservation = new Reservation(salle, utilisateur,
                reference(), reference().plusHours(2), 12);

        utilisateur.ajouterReservation(reservation);

        assertEquals(1, utilisateur.getReservations().size());
        assertSame(utilisateur, reservation.getUtilisateur(),
                "le cote proprietaire doit pointer sur le meme utilisateur");
    }

    @Test
    @DisplayName("Retirer une reservation nettoie les deux cotes de la relation")
    void utilisateur_retirerReservation_maintientLaRelationBidirectionnelle() {
        Utilisateur utilisateur = new Utilisateur("Alice Dupont", "alice.dupont@example.com");
        Salle salle = new Salle("Salle A", 20, "Batiment A");
        Reservation reservation = new Reservation(salle, utilisateur,
                reference(), reference().plusHours(2), 12);
        utilisateur.ajouterReservation(reservation);

        utilisateur.retirerReservation(reservation);

        assertTrue(utilisateur.getReservations().isEmpty());
        assertEquals(null, reservation.getUtilisateur());
    }

    @Test
    @DisplayName("Une reservation non persistee est EN_ATTENTE et en version 0")
    void reservation_valeursParDefaut() {
        Reservation reservation = new Reservation(new Salle("Salle A", 20, "Batiment A"),
                new Utilisateur("Alice Dupont", "alice.dupont@example.com"),
                reference(), reference().plusHours(2), 12);

        assertEquals(StatutReservation.EN_ATTENTE, reservation.getStatut());
        assertEquals(0, reservation.getVersion());
        assertEquals(12, reservation.getNombrePersonnes());
        assertEquals(null, reservation.getMotif());
    }

    @Test
    @DisplayName("duree() calcule l'ecart entre le debut et la fin")
    void reservation_duree() {
        Reservation reservation = new Reservation(new Salle("Salle A", 20, "Batiment A"),
                new Utilisateur("Alice Dupont", "alice.dupont@example.com"),
                reference(), reference().plusHours(2).plusMinutes(30), 12);

        assertEquals(Duration.ofMinutes(150), reservation.duree());
    }

    @Test
    @DisplayName("chevauche() detecte un recouvrement partiel dans les deux sens")
    void reservation_chevauche_recouvrementPartiel() {
        Reservation existante = new Reservation(new Salle("Salle A", 20, "Batiment A"),
                new Utilisateur("Alice Dupont", "alice.dupont@example.com"),
                reference(), reference().plusHours(2), 12);

        assertTrue(existante.chevauche(reference().plusMinutes(30), reference().plusHours(3)),
                "creneau qui commence pendant la reservation");
        assertTrue(existante.chevauche(reference().minusHours(1), reference().plusHours(1)),
                "creneau qui finit pendant la reservation");
        assertTrue(existante.chevauche(reference().minusHours(1), reference().plusHours(3)),
                "creneau qui englobe la reservation");
        assertTrue(existante.chevauche(reference().plusMinutes(15), reference().plusMinutes(45)),
                "creneau inclus dans la reservation");
    }

    @Test
    @DisplayName("chevauche() ignore les creneaux adjacents et disjoints")
    void reservation_chevauche_neDetectePasLesCreneauxAdjacents() {
        Reservation existante = new Reservation(new Salle("Salle A", 20, "Batiment A"),
                new Utilisateur("Alice Dupont", "alice.dupont@example.com"),
                reference(), reference().plusHours(2), 12);

        assertFalse(existante.chevauche(reference().plusHours(2), reference().plusHours(3)),
                "fin de l'un == debut de l'autre : pas de conflit");
        assertFalse(existante.chevauche(reference().minusHours(2), reference()),
                "debut de l'un == fin de l'autre : pas de conflit");
        assertFalse(existante.chevauche(reference().minusHours(3), reference().minusHours(1)),
                "creneau entierement anterieur");
        assertFalse(existante.chevauche(reference().plusHours(3), reference().plusHours(4)),
                "creneau entierement posterieur");
    }

    @Test
    @DisplayName("Un statut peut etre change par le setter")
    void reservation_setStatut() {
        Reservation reservation = new Reservation(new Salle("Salle A", 20, "Batiment A"),
                new Utilisateur("Alice Dupont", "alice.dupont@example.com"),
                reference(), reference().plusHours(2), 12);

        reservation.setStatut(StatutReservation.CONFIRMEE);

        assertEquals(StatutReservation.CONFIRMEE, reservation.getStatut());
    }

    @Test
    @DisplayName("L'egalite des salles repose sur le nom")
    void salle_egaliteSurLeNom() {
        Salle premiere = new Salle("Salle A", 20, "Batiment A");
        Salle memeNom = new Salle("Salle A", 99, "Batiment Z");
        Salle autreNom = new Salle("Salle B", 20, "Batiment A");

        assertEquals(premiere, memeNom);
        assertEquals(premiere.hashCode(), memeNom.hashCode());
        assertNotEquals(premiere, autreNom);
    }

    @Test
    @DisplayName("L'egalite des utilisateurs repose sur l'email")
    void utilisateur_egaliteSurLEmail() {
        Utilisateur premier = new Utilisateur("Alice Dupont", "alice.dupont@example.com");
        Utilisateur memeEmail = new Utilisateur("Alice D.", "alice.dupont@example.com");
        Utilisateur autreEmail = new Utilisateur("Alice Dupont", "autre@example.com");

        assertEquals(premier, memeEmail);
        assertEquals(premier.hashCode(), memeEmail.hashCode());
        assertNotEquals(premier, autreEmail);
    }

    @Test
    @DisplayName("L'egalite des equipements repose sur le nom")
    void equipement_egaliteSurLeNom() {
        Equipement premier = new Equipement("Projecteur 4K", "VIDEO");
        Equipement memeNom = new Equipement("Projecteur 4K", "INFORMATIQUE");
        Equipement autreNom = new Equipement("Tableau blanc", "MOBILIER");

        assertEquals(premier, memeNom);
        assertEquals(premier.hashCode(), memeNom.hashCode());
        assertNotEquals(premier, autreNom);
    }

    @Test
    @DisplayName("L'egalite des reservations repose sur l'identifiant, pas sur le creneau")
    void reservation_egaliteSurLIdentifiant() {
        Salle salle = new Salle("Salle A", 20, "Batiment A");
        Utilisateur utilisateur = new Utilisateur("Alice Dupont", "alice.dupont@example.com");

        Reservation premiere = new Reservation(salle, utilisateur,
                reference(), reference().plusHours(2), 12);
        Reservation memeCreneau = new Reservation(salle, utilisateur,
                reference(), reference().plusHours(2), 12);

        assertNotEquals(premiere, memeCreneau,
                "deux reservations non persistees n'ont pas encore d'identifiant : "
                        + "elles ne sont pas interchangeables");
        assertNotEquals(premiere, null);
        assertNotEquals(premiere, "Reservation");
        assertEquals(premiere, premiere);
    }

    @Test
    @DisplayName("Le statut expose ses trois valeurs metier")
    void statutReservation_exposeTroisValeurs() {
        assertEquals(3, StatutReservation.values().length);
        assertEquals(StatutReservation.EN_ATTENTE, StatutReservation.valueOf("EN_ATTENTE"));
        assertEquals(StatutReservation.CONFIRMEE, StatutReservation.valueOf("CONFIRMEE"));
        assertEquals(StatutReservation.ANNULEE, StatutReservation.valueOf("ANNULEE"));
    }
}
