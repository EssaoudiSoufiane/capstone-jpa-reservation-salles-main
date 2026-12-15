package com.example.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.example.model.Equipement;
import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.StatutReservation;
import com.example.model.Utilisateur;
import com.example.service.CapaciteDepasseeException;
import com.example.service.ConflitReservationException;
import com.example.service.ReservationService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.persistence.PersistenceException;

/**
 * Tests du coeur metier : {@link ReservationService}.
 *
 * <p>Le service est le seul endroit ou les regles metier sont appliquees. Ces tests
 * couvrent les trois familles de comportement :</p>
 *
 * <ul>
 *   <li>les <strong>regles de validation</strong> (creneau, capacite, entite absente) ;</li>
 *   <li>les <strong>transitions d'etat</strong> (creation, confirmation, annulation,
 *       deplacement, suppression) ;</li>
 *   <li>les <strong>requetes</strong> (JPQL de l'enonce, equivalent Criteria, recherche
 *       multi-criteres, pagination, salles disponibles).</li>
 * </ul>
 */
class ReservationServiceTest extends AbstractJpaTest {

    // ==================================================================
    // Referentiel
    // ==================================================================

    @Test
    @DisplayName("creerUtilisateur persiste un utilisateur relisible par email")
    void creerUtilisateur_persiste() {
        Utilisateur cree = service.creerUtilisateur("Zoe Martin", "zoe.martin@example.com",
                "0700000000");

        assertNotNull(cree.getId());
        assertNotNull(utilisateurParEmail("zoe.martin@example.com"));
        assertEquals("Zoe Martin", cree.getNom());
        assertEquals("0700000000", cree.getTelephone());
        assertEquals(0, cree.getVersion(), "une entite neuve demarre en version 0");
    }

    @Test
    @DisplayName("creerUtilisateur refuse un email deja utilise")
    void creerUtilisateur_refuseUnEmailDuplique() {
        service.creerUtilisateur("Zoe Martin", "zoe.martin@example.com", "0700000000");

        assertThrows(PersistenceException.class,
                () -> service.creerUtilisateur("Zoe Bis", "zoe.martin@example.com", "0700000001"),
                "l'unicite de l'email est garantie par la base, pas par un test en memoire");
    }

    @Test
    @DisplayName("creerSalle persiste la salle et sa description")
    void creerSalle_persisteAvecDescription() {
        Salle creee = service.creerSalle("Salle D", 30, "Batiment C", "Nouvelle salle modulable.");

        assertNotNull(creee.getId());
        assertEquals(30, creee.getCapacite());
        assertEquals("Batiment C", creee.getBatiment());
        assertEquals("Nouvelle salle modulable.", creee.getDescription(),
                "la description est une colonne ajoutee par la migration 2.0");
    }

    @Test
    @DisplayName("creerSalle accepte une description nulle")
    void creerSalle_accepteUneDescriptionNulle() {
        Salle creee = service.creerSalle("Salle E", 10, "Batiment C", null);

        assertNotNull(creee.getId());
        assertNull(creee.getDescription());
    }

    @Test
    @DisplayName("creerEquipement persiste un equipement categorie")
    void creerEquipement_persiste() {
        Equipement cree = service.creerEquipement("Ecran tactile", "INFORMATIQUE");

        assertNotNull(cree.getId());
        assertEquals("Ecran tactile", cree.getNom());
        assertEquals("INFORMATIQUE", cree.getCategorie());
    }

    @Test
    @DisplayName("equiper relie la salle et l'equipement dans les deux sens")
    void equiper_relieLesDeuxCotes() {
        Salle salle = service.creerSalle("Salle D", 30, "Batiment C", null);
        Equipement equipement = service.creerEquipement("Ecran tactile", "INFORMATIQUE");

        Salle resultat = service.equiper(salle.getId(), equipement.getId());

        assertSame(salle, resultat);
        assertTrue(salle.getEquipements().contains(equipement));
        assertTrue(equipement.getSalles().contains(salle),
                "le cote inverse est indispensable aux requetes sur e.categorie");
    }

    @Test
    @DisplayName("equiper refuse un identifiant d'equipement inconnu")
    void equiper_refuseUnEquipementInconnu() {
        Salle salle = service.creerSalle("Salle D", 30, "Batiment C", null);

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.equiper(salle.getId(), 9999L));
        assertTrue(erreur.getMessage().contains("9999"));
    }

    // ==================================================================
    // Creation de reservation
    // ==================================================================

    @Test
    @DisplayName("creerReservation persiste une reservation en attente rattachee a son utilisateur")
    void creerReservation_persisteUneReservationEnAttente() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();
        LocalDateTime fin = debut.plusHours(2);

        Reservation creee = service.creerReservation(salleA.getId(), alice.getId(), debut, fin,
                10, "Revue de direction");

        assertNotNull(creee.getId(), "l'identifiant est genere a l'insertion");
        assertEquals(StatutReservation.EN_ATTENTE, creee.getStatut(),
                "une reservation nait toujours en attente");
        assertEquals("Revue de direction", creee.getMotif());
        assertEquals(debut, creee.getDateDebut());
        assertEquals(fin, creee.getDateFin());
        assertEquals(10, creee.getNombrePersonnes());
        assertEquals(0, creee.getVersion());
        assertSame(salleA, creee.getSalle());
        assertSame(alice, creee.getUtilisateur());
        assertTrue(alice.getReservations().contains(creee),
                "l'utilisateur doit voir la reservation : les deux cotes sont maintenus");
        assertEquals(14L, compterReservations());
    }

    @Test
    @DisplayName("creerReservation refuse une salle inconnue")
    void creerReservation_refuseUneSalleInconnue() {
        initialiserDonnees();
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(9999L, alice.getId(), creneauLibre(),
                        creneauLibre().plusHours(1), 5, null));
        assertTrue(erreur.getMessage().contains("Aucune salle"));
    }

    @Test
    @DisplayName("creerReservation refuse un utilisateur inconnu")
    void creerReservation_refuseUnUtilisateurInconnu() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(salleA.getId(), 9999L, creneauLibre(),
                        creneauLibre().plusHours(1), 5, null));
        assertTrue(erreur.getMessage().contains("Aucun utilisateur"));
    }

    @Test
    @DisplayName("creerReservation refuse un identifiant de salle nul")
    void creerReservation_refuseUneSalleNulle() {
        initialiserDonnees();
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(null, alice.getId(), creneauLibre(),
                        creneauLibre().plusHours(1), 5, null));
    }

    @Test
    @DisplayName("creerReservation refuse une date de fin anterieure ou egale au debut")
    void creerReservation_refuseUnCreneauInverse() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(salleA.getId(), alice.getId(), debut,
                        debut.minusHours(1), 5, null));
        assertTrue(erreur.getMessage().contains("posterieure"));

        assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(salleA.getId(), alice.getId(), debut, debut, 5, null),
                "un creneau de duree nulle est refuse");
    }

    @Test
    @DisplayName("creerReservation refuse des dates nulles")
    void creerReservation_refuseDesDatesNulles() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(salleA.getId(), alice.getId(), null, null, 5, null));
        assertTrue(erreur.getMessage().contains("obligatoires"));
    }

    @Test
    @DisplayName("creerReservation refuse un effectif superieur a la capacite de la salle")
    void creerReservation_refuseUnEffectifTropGrand() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.creerReservation(salleA.getId(), alice.getId(), creneauLibre(),
                        creneauLibre().plusHours(1), 21, null));

        assertTrue(erreur.getMessage().contains("Salle A"));
        assertTrue(erreur.getMessage().contains("20"));
        assertEquals(13L, compterReservations(),
                "une creation refusee ne doit rien laisser en base");
    }

    @Test
    @DisplayName("creerReservation refuse un effectif nul ou negatif")
    void creerReservation_refuseUnEffectifNonPositif() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        for (int effectif : new int[]{0, -3}) {
            CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                    () -> service.creerReservation(salleA.getId(), alice.getId(), creneauLibre(),
                            creneauLibre().plusHours(1), effectif, null),
                    "effectif " + effectif + " : doit etre refuse");
            assertTrue(erreur.getMessage().contains("positif"));
        }
    }

    @Test
    @DisplayName("creerReservation accepte un effectif egal a la capacite exacte")
    void creerReservation_accepteLaCapaciteExacte() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");

        Reservation creee = service.creerReservation(salleA.getId(), alice.getId(), creneauLibre(),
                creneauLibre().plusHours(1), 20, null);

        assertEquals(20, creee.getNombrePersonnes());
    }

    // ==================================================================
    // Conflits de creneau
    // ==================================================================

    @Test
    @DisplayName("creerReservation refuse un creneau qui chevauche une reservation active")
    void creerReservation_refuseUnChevauchement() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        Utilisateur bruno = utilisateurParEmail("bruno.leroy@example.com");
        LocalDateTime debut = creneauLibre();

        Reservation existante = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "Premier");

        ConflitReservationException erreur = assertThrows(ConflitReservationException.class,
                () -> service.creerReservation(salleA.getId(), bruno.getId(),
                        debut.plusMinutes(30), debut.plusHours(3), 5, "Second"));

        assertEquals(salleA.getId(), erreur.getSalleId());
        assertEquals(existante.getId(), erreur.getReservationEnConflitId(),
                "l'exception doit designer la reservation fautive, pas seulement la salle");
        assertTrue(erreur.getMessage().contains("deja reservee"));
        assertEquals(14L, compterReservations());
    }

    @Test
    @DisplayName("Deux creneaux adjacents ne se chevauchent pas")
    void creerReservation_accepteDesCreneauxAdjacents() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        service.creerReservation(salleA.getId(), alice.getId(), debut, debut.plusHours(2), 10, "Matin");
        Reservation apresMidi = service.creerReservation(salleA.getId(), alice.getId(),
                debut.plusHours(2), debut.plusHours(4), 10, "Apres-midi");

        assertNotNull(apresMidi.getId(),
                "la borne de fin exclue autorise deux creneaux qui se touchent");
        assertEquals(15L, compterReservations());
    }

    @Test
    @DisplayName("Deux salles differentes autorisent le meme creneau")
    void creerReservation_autoriseDeuxSallesAuMemeCreneau() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Salle salleB = salleParNom("Salle B");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        service.creerReservation(salleA.getId(), alice.getId(), debut, debut.plusHours(2), 10, "A");
        Reservation enB = service.creerReservation(salleB.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "B");

        assertNotNull(enB.getId());
        assertEquals(15L, compterReservations());
    }

    @Test
    @DisplayName("Une reservation annulee ne bloque plus le creneau")
    void creerReservation_ignoreLesReservationsAnnulees() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        Reservation premiere = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "Premier");
        service.annulerReservation(premiere.getId());

        Reservation seconde = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "Reprise du creneau");

        assertNotNull(seconde.getId(),
                "le creneau libere par une annulation doit redevenir disponible");
        assertEquals(StatutReservation.EN_ATTENTE, seconde.getStatut());
    }

    // ==================================================================
    // Transitions d'etat
    // ==================================================================

    @Test
    @DisplayName("confirmerReservation passe la reservation en confirmee")
    void confirmerReservation_changeLeStatut() {
        initialiserDonnees();
        Reservation enAttente = reservationDuJeuDeDonnees("Cours de bases de donnees");
        assertEquals(StatutReservation.EN_ATTENTE, enAttente.getStatut());

        Reservation confirmee = service.confirmerReservation(enAttente.getId());

        assertEquals(StatutReservation.CONFIRMEE, confirmee.getStatut());
        assertEquals(StatutReservation.CONFIRMEE,
                service.trouverReservation(enAttente.getId()).getStatut(),
                "le changement est bien valide en base");
    }

    @Test
    @DisplayName("annulerReservation passe la reservation en annulee")
    void annulerReservation_changeLeStatut() {
        initialiserDonnees();
        Reservation confirmee = reservationDuJeuDeDonnees("Comite de pilotage");

        Reservation annulee = service.annulerReservation(confirmee.getId());

        assertEquals(StatutReservation.ANNULEE, annulee.getStatut());
    }

    @Test
    @DisplayName("changerStatut refuse une reservation inconnue")
    void changerStatut_refuseUneReservationInconnue() {
        initialiserDonnees();

        CapaciteDepasseeException erreur = assertThrows(CapaciteDepasseeException.class,
                () -> service.changerStatut(9999L, StatutReservation.CONFIRMEE));
        assertTrue(erreur.getMessage().contains("Aucune reservation"));
    }

    @Test
    @DisplayName("modifierMotif met a jour le motif sans toucher au creneau")
    void modifierMotif_metAJourLeMotif() {
        initialiserDonnees();
        Reservation reservation = reservationDuJeuDeDonnees("Revue de sprint");
        LocalDateTime debut = reservation.getDateDebut();

        Reservation modifiee = service.modifierMotif(reservation.getId(), "Revue de sprint (reportee)");

        assertEquals("Revue de sprint (reportee)", modifiee.getMotif());
        assertEquals(debut, modifiee.getDateDebut());
        assertEquals("Revue de sprint (reportee)",
                service.trouverReservation(reservation.getId()).getMotif());
    }

    @Test
    @DisplayName("supprimerReservation retire la ligne et la detache de son utilisateur")
    void supprimerReservation_detacheEtSupprime() {
        initialiserDonnees();
        Reservation reservation = reservationDuJeuDeDonnees("Atelier UML");
        Long identifiant = reservation.getId();
        Utilisateur proprietaire = reservation.getUtilisateur();
        assertEquals(3, proprietaire.getReservations().size());

        service.supprimerReservation(identifiant);

        assertNull(service.trouverReservation(identifiant), "la reservation a disparu");
        assertEquals(12L, compterReservations());
        assertEquals(2, proprietaire.getReservations().size(),
                "le cote utilisateur est nettoye avant la suppression");
    }

    @Test
    @DisplayName("supprimerReservation refuse une reservation inconnue")
    void supprimerReservation_refuseUneReservationInconnue() {
        initialiserDonnees();

        assertThrows(CapaciteDepasseeException.class, () -> service.supprimerReservation(9999L));
    }

    // ==================================================================
    // Deplacement
    // ==================================================================

    @Test
    @DisplayName("deplacerReservation deplace le creneau et l'effectif")
    void deplacerReservation_deplaceLeCreneau() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        Reservation reservation = service.creerReservation(salleA.getId(), alice.getId(),
                creneauLibre(), creneauLibre().plusHours(1), 5, "A deplacer");
        LocalDateTime nouveauDebut = creneauLibre().plusDays(1);

        Reservation deplacee = service.deplacerReservation(reservation.getId(), nouveauDebut,
                nouveauDebut.plusHours(3), 15);

        assertEquals(nouveauDebut, deplacee.getDateDebut());
        assertEquals(nouveauDebut.plusHours(3), deplacee.getDateFin());
        assertEquals(15, deplacee.getNombrePersonnes());
    }

    @Test
    @DisplayName("deplacerReservation ne se detecte pas elle-meme comme conflit")
    void deplacerReservation_neSeDetectePasElleMeme() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();
        Reservation reservation = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 5, "Inchangee");

        Reservation deplacee = service.deplacerReservation(reservation.getId(), debut,
                debut.plusHours(2), 8);

        assertEquals(8, deplacee.getNombrePersonnes(),
                "sans exclusion de soi-meme, tout deplacement echouerait sur son propre creneau");
        assertEquals(debut, deplacee.getDateDebut());
    }

    @Test
    @DisplayName("deplacerReservation refuse un creneau occupe par une autre reservation")
    void deplacerReservation_refuseUnChevauchement() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        Reservation premiere = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 5, "Premiere");
        Reservation seconde = service.creerReservation(salleA.getId(), alice.getId(),
                debut.plusHours(3), debut.plusHours(4), 5, "Seconde");

        ConflitReservationException erreur = assertThrows(ConflitReservationException.class,
                () -> service.deplacerReservation(seconde.getId(), debut.plusHours(1),
                        debut.plusHours(2), 5));

        assertEquals(premiere.getId(), erreur.getReservationEnConflitId());
        assertEquals(debut.plusHours(3),
                service.trouverReservation(seconde.getId()).getDateDebut(),
                "un deplacement refuse laisse la reservation intacte");
    }

    @Test
    @DisplayName("deplacerReservation refuse un effectif superieur a la capacite")
    void deplacerReservation_refuseUnEffectifTropGrand() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        Reservation reservation = service.creerReservation(salleA.getId(), alice.getId(),
                creneauLibre(), creneauLibre().plusHours(1), 5, "Petite");

        assertThrows(CapaciteDepasseeException.class,
                () -> service.deplacerReservation(reservation.getId(), creneauLibre().plusDays(2),
                        creneauLibre().plusDays(2).plusHours(1), 50));
    }

    @Test
    @DisplayName("deplacerReservation refuse une reservation inconnue")
    void deplacerReservation_refuseUneReservationInconnue() {
        initialiserDonnees();

        assertThrows(CapaciteDepasseeException.class,
                () -> service.deplacerReservation(9999L, creneauLibre(),
                        creneauLibre().plusHours(1), 5));
    }

    // ==================================================================
    // Requetes de l'enonce : JPQL et Criteria
    // ==================================================================

    @Test
    @DisplayName("listerReservations retourne les treize reservations triees par date")
    void listerReservations_estTrieParDate() {
        initialiserDonnees();

        List<Reservation> reservations = service.listerReservations();

        assertEquals(13, reservations.size());
        for (int i = 1; i < reservations.size(); i++) {
            assertFalse(reservations.get(i).getDateDebut()
                            .isBefore(reservations.get(i - 1).getDateDebut()),
                    "le tri par date de debut doit etre croissant");
        }
    }

    @Test
    @DisplayName("trouverReservation retourne null pour un identifiant inconnu")
    void trouverReservation_retourneNullSiAbsente() {
        initialiserDonnees();

        assertNull(service.trouverReservation(9999L));
    }

    @Test
    @DisplayName("reservationsParSalleApres filtre par salle et par date")
    void reservationsParSalleApres_filtreCorrectement() {
        initialiserDonnees();

        assertEquals(3, service.reservationsParSalleApres("Salle A",
                LocalDate.now().minusDays(10).atTime(0, 0)).size());
        assertEquals(0, service.reservationsParSalleApres("Salle A", demain9h().plusDays(1)).size(),
                "aucune reservation de Salle A ne commence apres demain 9 h + 1 jour");
        assertEquals(0, service.reservationsParSalleApres("Salle Inexistante",
                LocalDate.now().minusDays(10).atTime(0, 0)).size());
    }

    @Test
    @DisplayName("reservationsParSalleApres retourne un resultat trie par date de debut")
    void reservationsParSalleApres_estTrie() {
        initialiserDonnees();

        List<Reservation> resultats = service.reservationsParSalleApres("Salle A",
                LocalDate.now().minusDays(10).atTime(0, 0));

        for (int i = 1; i < resultats.size(); i++) {
            assertFalse(resultats.get(i).getDateDebut()
                    .isBefore(resultats.get(i - 1).getDateDebut()));
        }
    }

    @Test
    @DisplayName("La version Criteria retourne exactement le meme resultat que la version JPQL")
    void reservationsParSalleApresCriteria_equivalenteAuxJpql() {
        initialiserDonnees();
        List<LocalDateTime> bornes = new ArrayList<>();
        bornes.add(LocalDate.now().minusDays(10).atTime(0, 0));
        bornes.add(LocalDateTime.now());
        bornes.add(demain9h());
        bornes.add(demain9h().plusHours(1));
        bornes.add(demain9h().plusDays(1));

        for (String nomSalle : new String[]{"Salle A", "Salle B", "Amphi 1", "Salle Inexistante"}) {
            for (LocalDateTime borne : bornes) {
                List<Long> parJpql = identifiants(
                        service.reservationsParSalleApres(nomSalle, borne));
                List<Long> parCriteria = identifiants(
                        service.reservationsParSalleApresCriteria(nomSalle, borne));

                assertEquals(parJpql, parCriteria,
                        "divergence pour " + nomSalle + " apres " + borne);
            }
        }
    }

    // ==================================================================
    // Recherche multi-criteres et pagination
    // ==================================================================

    @Test
    @DisplayName("rechercher sans critere retourne tout le jeu de donnees")
    void rechercher_sansCritere_retourneTout() {
        initialiserDonnees();

        assertEquals(13, service.rechercher(null, null, null, null).size());
        assertEquals(13, service.rechercher("", "", null, null).size(),
                "une chaine vide equivaut a l'absence de critere");
    }

    @Test
    @DisplayName("rechercher filtre par salle, par utilisateur et par statut")
    void rechercher_filtreParCritereUnique() {
        initialiserDonnees();

        assertEquals(3, service.rechercher("Salle A", null, null, null).size());
        assertEquals(3, service.rechercher(null, "alice.dupont@example.com", null, null).size());
        assertEquals(1, service.rechercher(null, null, StatutReservation.ANNULEE, null).size());
        assertEquals(8, service.rechercher(null, null, StatutReservation.CONFIRMEE, null).size());
        assertEquals(4, service.rechercher(null, null, StatutReservation.EN_ATTENTE, null).size());
        assertEquals(0, service.rechercher("Salle Inexistante", null, null, null).size());
    }

    @Test
    @DisplayName("rechercher combine les criteres avec un ET logique")
    void rechercher_combineLesCriteres() {
        initialiserDonnees();

        assertEquals(2, service.rechercher("Salle A", null, StatutReservation.CONFIRMEE, null).size());
        assertEquals(1, service.rechercher("Salle A", null, StatutReservation.EN_ATTENTE, null).size());
        assertEquals(1, service.rechercher("Salle A", "alice.dupont@example.com", null, null).size());
        assertEquals(0, service.rechercher("Salle B", "alice.dupont@example.com", null, null).size(),
                "Alice n'a aucune reservation en Salle B");
        assertEquals(0, service.rechercher("Salle A", null, StatutReservation.ANNULEE, null).size());
    }

    @Test
    @DisplayName("rechercher filtre sur la date de debut avec un strictement superieur")
    void rechercher_filtreParDate() {
        initialiserDonnees();

        assertEquals(13, service.rechercher(null, null, null,
                LocalDate.now().minusDays(10).atTime(0, 0)).size());
        assertEquals(0, service.rechercher(null, null, null, creneauLibre()).size(),
                "aucune reservation du jeu de donnees ne commence dans un an");
    }

    @Test
    @DisplayName("rechercher pagine le resultat sans recouvrement ni perte")
    void rechercher_pagineLeResultat() {
        initialiserDonnees();

        List<Long> page0 = identifiants(service.rechercher(null, null, null, null, 0, 5));
        List<Long> page1 = identifiants(service.rechercher(null, null, null, null, 1, 5));
        List<Long> page2 = identifiants(service.rechercher(null, null, null, null, 2, 5));

        assertEquals(5, page0.size());
        assertEquals(5, page1.size());
        assertEquals(3, page2.size());

        Set<Long> vus = new HashSet<>(page0);
        assertEquals(page0.size(), vus.size(), "une page ne contient pas de doublon");
        vus.addAll(page1);
        vus.addAll(page2);
        assertEquals(13, vus.size(), "les trois pages couvrent exactement le jeu de donnees");
    }

    @Test
    @DisplayName("rechercher desactive la pagination si la taille ou la page est invalide")
    void rechercher_desactiveLaPaginationInvalide() {
        initialiserDonnees();

        assertEquals(13, service.rechercher(null, null, null, null, 0, -1).size());
        assertEquals(13, service.rechercher(null, null, null, null, 0, 0).size());
        assertEquals(13, service.rechercher(null, null, null, null, -1, 5).size(),
                "une page negative desactive la pagination au lieu de lever une exception");
    }

    @Test
    @DisplayName("rechercher respecte l'ordre date de debut puis identifiant")
    void rechercher_estDeterministe() {
        initialiserDonnees();

        List<Long> premier = identifiants(service.rechercher(null, null, null, null));
        List<Long> second = identifiants(service.rechercher(null, null, null, null));

        assertEquals(premier, second,
                "sans tri secondaire sur l'identifiant, deux executions pourraient diverger");
    }

    // ==================================================================
    // Salles disponibles
    // ==================================================================

    @Test
    @DisplayName("sallesDisponibles retourne les salles libres triees par capacite decroissante")
    void sallesDisponibles_trieParCapaciteDecroissante() {
        initialiserDonnees();

        List<Salle> disponibles = service.sallesDisponibles(creneauLibre(),
                creneauLibre().plusHours(2), 20);

        assertEquals(noms(disponibles),
                List.of("Amphi 1", "Salle Info 1", "Salle Info 2", "Salle A"));
    }

    @Test
    @DisplayName("sallesDisponibles filtre sur la capacite minimale")
    void sallesDisponibles_filtreSurLaCapacite() {
        initialiserDonnees();

        assertEquals(List.of("Amphi 1"),
                noms(service.sallesDisponibles(creneauLibre(), creneauLibre().plusHours(2), 25)));
        assertEquals(6,
                service.sallesDisponibles(creneauLibre(), creneauLibre().plusHours(2), 1).size());
        assertEquals(0,
                service.sallesDisponibles(creneauLibre(), creneauLibre().plusHours(2), 200).size());
    }

    @Test
    @DisplayName("sallesDisponibles exclut la salle occupee par une reservation active")
    void sallesDisponibles_exclutLaSalleOccupee() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();
        Reservation occupation = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "Occupation");

        assertEquals(List.of("Amphi 1", "Salle Info 1", "Salle Info 2"),
                noms(service.sallesDisponibles(debut, debut.plusHours(2), 20)));

        service.annulerReservation(occupation.getId());

        assertEquals(List.of("Amphi 1", "Salle Info 1", "Salle Info 2", "Salle A"),
                noms(service.sallesDisponibles(debut, debut.plusHours(2), 20)),
                "une fois la reservation annulee, la salle redevient disponible");
    }

    @Test
    @DisplayName("sallesDisponibles ignore les reservations annulees du jeu de donnees")
    void sallesDisponibles_ignoreLesAnnulationsDuJeuDeDonnees() {
        initialiserDonnees();
        LocalDateTime hier14h = LocalDate.now().minusDays(1).atTime(14, 0);

        List<Salle> disponibles = service.sallesDisponibles(hier14h, hier14h.plusHours(2), 20);

        assertTrue(noms(disponibles).contains("Salle Info 2"),
                "sa seule reservation sur ce creneau est annulee : la salle reste disponible");
    }

    @Test
    @DisplayName("sallesDisponiblesAvecEquipement restreint a la categorie demandee")
    void sallesDisponiblesAvecEquipement_filtreParCategorie() {
        initialiserDonnees();
        LocalDateTime debut = creneauLibre();

        assertEquals(List.of("Amphi 1", "Salle Info 1", "Salle A"),
                noms(service.sallesDisponiblesAvecEquipement(debut, debut.plusHours(2), 20, "VIDEO")));
        assertEquals(List.of("Salle A"),
                noms(service.sallesDisponiblesAvecEquipement(debut, debut.plusHours(2), 20, "MOBILIER")));
        assertEquals(List.of("Salle Info 1", "Salle Info 2"),
                noms(service.sallesDisponiblesAvecEquipement(debut, debut.plusHours(2), 20,
                        "INFORMATIQUE")));
        assertEquals(0,
                noms(service.sallesDisponiblesAvecEquipement(debut, debut.plusHours(2), 20,
                        "INEXISTANTE")).size());
    }

    @Test
    @DisplayName("sallesDisponiblesAvecEquipement ne duplique pas une salle multi-equipee")
    void sallesDisponiblesAvecEquipement_neDupliquePas() {
        initialiserDonnees();
        LocalDateTime debut = creneauLibre();

        List<Salle> disponibles = service.sallesDisponiblesAvecEquipement(debut,
                debut.plusHours(2), 20, "VIDEO");

        assertEquals(disponibles.size(), new HashSet<>(disponibles).size(),
                "Amphi 1 possede deux equipements VIDEO : DISTINCT doit la compter une fois");
        assertTrue(noms(disponibles).contains("Amphi 1"));
    }

    // ==================================================================
    // Conflits et disponibilite
    // ==================================================================

    @Test
    @DisplayName("conflitsPour retrouve les chevauchements et ignore les annulations")
    void conflitsPour_retrouveLesChevauchements() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        assertTrue(service.conflitsPour(salleA.getId(), debut, debut.plusHours(2)).isEmpty());

        Reservation reservation = service.creerReservation(salleA.getId(), alice.getId(), debut,
                debut.plusHours(2), 10, "Occupation");

        assertEquals(1, service.conflitsPour(salleA.getId(), debut.plusMinutes(15),
                debut.plusMinutes(45)).size(), "un recouvrement partiel suffit");
        assertEquals(1, service.conflitsPour(salleA.getId(), debut.minusHours(1),
                debut.plusHours(5)).size(), "un creneau englobant detecte le conflit");
        assertTrue(service.conflitsPour(salleA.getId(), debut.plusHours(2),
                debut.plusHours(3)).isEmpty(), "les bornes touchees ne se chevauchent pas");

        service.annulerReservation(reservation.getId());

        assertTrue(service.conflitsPour(salleA.getId(), debut, debut.plusHours(2)).isEmpty());
    }

    @Test
    @DisplayName("estDisponible resume conflitsPour en un booleen")
    void estDisponible_resumeLesConflits() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        assertTrue(service.estDisponible(salleA.getId(), debut, debut.plusHours(2)));

        service.creerReservation(salleA.getId(), alice.getId(), debut, debut.plusHours(2), 10, "X");

        assertFalse(service.estDisponible(salleA.getId(), debut, debut.plusHours(2)));
    }

    @Test
    @DisplayName("compterReservationsActives exclut les reservations annulees")
    void compterReservationsActives_exclutLesAnnulations() {
        initialiserDonnees();

        assertEquals(3L, service.compterReservationsActives("Salle A"));
        assertEquals(2L, service.compterReservationsActives("Salle B"));
        assertEquals(1L, service.compterReservationsActives("Salle Info 2"),
                "Salle Info 2 n'a qu'une reservation active : la seconde est annulee");
        assertEquals(0L, service.compterReservationsActives("Salle Inexistante"));
    }

    // ==================================================================
    // Transaction
    // ==================================================================

    @Test
    @DisplayName("Le service participe a une transaction deja ouverte au lieu d'en demarrer une")
    void service_rejointUneTransactionExistante() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        dansUneTransaction(() -> {
            service.creerReservation(salleA.getId(), alice.getId(), debut, debut.plusHours(1),
                    5, "Dans la transaction de l'appelant");
            assertEquals(14L, service.listerReservations().size(),
                    "la reservation est visible dans la transaction courante");
        });

        assertEquals(14L, compterReservations());
    }

    @Test
    @DisplayName("Un echec du service annule la transaction de l'appelant")
    void service_marqueLaTransactionEnRollbackEnCasDEchec() {
        initialiserDonnees();
        Salle salleA = salleParNom("Salle A");
        Utilisateur alice = utilisateurParEmail("alice.dupont@example.com");
        LocalDateTime debut = creneauLibre();

        assertThrows(CapaciteDepasseeException.class, () -> dansUneTransaction(() -> {
            service.creerReservation(salleA.getId(), alice.getId(), debut, debut.plusHours(1),
                    5, "Valide");
            service.creerReservation(salleA.getId(), alice.getId(), debut.plusHours(2),
                    debut.plusHours(3), 500, "Effectif impossible");
        }));

        em.clear();
        assertEquals(13L, compterReservations(),
                "l'echec du second appel doit annuler aussi le premier");
    }

    // ==================================================================
    // Aides
    // ==================================================================

    private long compterReservations() {
        return em.createQuery("SELECT COUNT(r) FROM Reservation r", Long.class).getSingleResult();
    }

    private Reservation reservationDuJeuDeDonnees(String motif) {
        return em.createQuery("SELECT r FROM Reservation r WHERE r.motif = :motif", Reservation.class)
                .setParameter("motif", motif)
                .getSingleResult();
    }

    private static List<Long> identifiants(List<Reservation> reservations) {
        List<Long> identifiants = new ArrayList<>();
        for (Reservation reservation : reservations) {
            identifiants.add(reservation.getId());
        }
        return identifiants;
    }

    private static List<String> noms(List<Salle> salles) {
        List<String> noms = new ArrayList<>();
        for (Salle salle : salles) {
            noms.add(salle.getNom());
        }
        return noms;
    }
}
