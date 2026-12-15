package com.example.model;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import javax.persistence.Version;

/**
 * Reservation d'une salle par un utilisateur sur un creneau.
 *
 * <p>C'est l'entite proprietaire des deux associations {@code @ManyToOne}. Elles sont
 * declarees {@code LAZY} : charger une reservation ne doit pas tirer la salle, ses
 * equipements et l'utilisateur dans le graphe d'objets sans raison explicite.</p>
 *
 * <p>Elle n'est pas placee dans le cache de second niveau : c'est l'entite la plus
 * modifiee de l'application (creation, annulation, deplacement), et un cache de
 * collection d'identifiants y apporterait plus de risques de coherence que de gain.</p>
 */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "salle_id", nullable = false)
    private Salle salle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utilisateur_id", nullable = false)
    private Utilisateur utilisateur;

    @Column(name = "date_debut", nullable = false)
    private LocalDateTime dateDebut;

    @Column(name = "date_fin", nullable = false)
    private LocalDateTime dateFin;

    @Column(name = "nombre_personnes", nullable = false)
    private int nombrePersonnes;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutReservation statut = StatutReservation.EN_ATTENTE;

    @Column(name = "motif", length = 255)
    private String motif;

    /** Compteur de version gere par Hibernate (verrouillage optimiste). */
    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected Reservation() {
        // requis par JPA
    }

    public Reservation(Salle salle, Utilisateur utilisateur,
                       LocalDateTime dateDebut, LocalDateTime dateFin, int nombrePersonnes) {
        this.salle = salle;
        this.utilisateur = utilisateur;
        this.dateDebut = dateDebut;
        this.dateFin = dateFin;
        this.nombrePersonnes = nombrePersonnes;
    }

    /** Duree du creneau reserve. */
    public Duration duree() {
        return Duration.between(dateDebut, dateFin);
    }

    /**
     * Deux creneaux se chevauchent si chacun commence avant que l'autre ne finisse.
     * Des creneaux simplement adjacents (fin de l'un == debut de l'autre) ne se
     * chevauchent pas.
     */
    public boolean chevauche(LocalDateTime debut, LocalDateTime fin) {
        return dateDebut.isBefore(fin) && dateFin.isAfter(debut);
    }

    public Long getId() {
        return id;
    }

    public Salle getSalle() {
        return salle;
    }

    public void setSalle(Salle salle) {
        this.salle = salle;
    }

    public Utilisateur getUtilisateur() {
        return utilisateur;
    }

    public void setUtilisateur(Utilisateur utilisateur) {
        this.utilisateur = utilisateur;
    }

    public LocalDateTime getDateDebut() {
        return dateDebut;
    }

    public void setDateDebut(LocalDateTime dateDebut) {
        this.dateDebut = dateDebut;
    }

    public LocalDateTime getDateFin() {
        return dateFin;
    }

    public void setDateFin(LocalDateTime dateFin) {
        this.dateFin = dateFin;
    }

    public int getNombrePersonnes() {
        return nombrePersonnes;
    }

    public void setNombrePersonnes(int nombrePersonnes) {
        this.nombrePersonnes = nombrePersonnes;
    }

    public StatutReservation getStatut() {
        return statut;
    }

    public void setStatut(StatutReservation statut) {
        this.statut = statut;
    }

    public String getMotif() {
        return motif;
    }

    public void setMotif(String motif) {
        this.motif = motif;
    }

    public int getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object autre) {
        if (this == autre) {
            return true;
        }
        if (!(autre instanceof Reservation)) {
            return false;
        }
        Reservation autreReservation = (Reservation) autre;
        return id != null && id.equals(autreReservation.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Reservation{id=" + id + ", salle=" + (salle == null ? null : salle.getNom())
                + ", utilisateur=" + (utilisateur == null ? null : utilisateur.getEmail())
                + ", debut=" + dateDebut + ", fin=" + dateFin
                + ", personnes=" + nombrePersonnes + ", statut=" + statut + "}";
    }
}
