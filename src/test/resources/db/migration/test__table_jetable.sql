-- Fixture de test : script volontairement tordu pour verifier le decoupage.
-- Une instruction peut tenir sur plusieurs lignes...
CREATE TABLE table_jetable (
    id BIGINT NOT NULL PRIMARY KEY,
    libelle VARCHAR(50) NOT NULL
);

-- ...et plusieurs instructions peuvent tenir sur une seule ligne.
INSERT INTO table_jetable (id, libelle) VALUES (1, 'premiere ligne'); INSERT INTO table_jetable (id, libelle) VALUES (2, 'deuxieme ligne');

/* Un commentaire de bloc
   qui s'etale sur plusieurs lignes
   doit etre retire integralement. */
INSERT INTO table_jetable (id, libelle) VALUES (3, 'troisieme ligne');

DROP TABLE table_jetable
