package com.example.service;

/**
 * Levee lorsqu'un creneau demande chevauche une reservation existante de la meme salle.
 *
 * <p>Exception <em>metier</em> : elle herite de {@code RuntimeException} pour ne pas
 * polluer les signatures, mais elle exprime une regle de gestion et non une erreur
 * technique. L'appelant est cense la rattraper pour informer l'utilisateur, pas pour
 * la laisser remonter jusqu'a la couche de presentation.</p>
 */
public class ConflitReservationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final Long salleId;
    private final Long reservationEnConflitId;

    public ConflitReservationException(String message, Long salleId, Long reservationEnConflitId) {
        super(message);
        this.salleId = salleId;
        this.reservationEnConflitId = reservationEnConflitId;
    }

    public Long getSalleId() {
        return salleId;
    }

    public Long getReservationEnConflitId() {
        return reservationEnConflitId;
    }
}
