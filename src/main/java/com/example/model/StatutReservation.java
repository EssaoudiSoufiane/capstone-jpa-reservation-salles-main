package com.example.model;

/**
 * Etats possibles d'une reservation.
 *
 * <p>Le statut est stocke en base sous forme de chaine ({@code @Enumerated(EnumType.STRING)})
 * afin de rester lisible dans la base et stable si l'ordre de declaration de l'enum evolue.</p>
 */
public enum StatutReservation {

    /** Reservation demandee mais non encore confirmee. */
    EN_ATTENTE,

    /** Reservation valide : elle occupe reellement la salle sur son creneau. */
    CONFIRMEE,

    /** Reservation annulee : elle ne bloque plus le creneau. */
    ANNULEE
}
