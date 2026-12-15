-- =====================================================================
-- Capstone "Reservation de salles" - migration v2.0
-- Ajout d'une description de salle + index unique sur l'email utilisateur
-- =====================================================================
-- Cette migration reprend mot pour mot les deux evolutions demandees par le
-- sujet du capstone :
--
--   ALTER TABLE salles ADD COLUMN description VARCHAR(255);
--   CREATE UNIQUE INDEX idx_utilisateur_email ON utilisateurs(email);
--
-- Precautions prises :
--   * la colonne ajoutee est NULLABLE : sur une table deja peuplee, un
--     "NOT NULL" sans valeur par defaut ferait echouer l'ALTER ;
--   * l'index est UNIQUE : il interdit deux comptes partageant la meme adresse,
--     ce que le mapping JPA exprime deja par @Column(unique = true) sur
--     Utilisateur.email ;
--   * CREATE UNIQUE INDEX echoue si des doublons existent deja. Avant de jouer
--     cette migration sur une base reelle, controler avec :
--         SELECT email, COUNT(*) FROM utilisateurs GROUP BY email HAVING COUNT(*) > 1;
--   * MigrationExecutor decoupe le fichier sur ";" : chaque instruction est
--     executee dans sa propre transaction, et l'echec de l'une annule les
--     suivantes.
-- =====================================================================

ALTER TABLE salles ADD COLUMN description VARCHAR(255);

CREATE UNIQUE INDEX idx_utilisateur_email ON utilisateurs (email);
