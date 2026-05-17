CREATE DATABASE IF NOT EXISTS knn_facial;
USE knn_facial;

CREATE TABLE IF NOT EXISTS rostros (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    nombre     VARCHAR(100) NOT NULL,
    desc0      DOUBLE NOT NULL,
    desc1      DOUBLE NOT NULL,
    desc2      DOUBLE NOT NULL,
    desc3      DOUBLE NOT NULL,
    desc4      DOUBLE NOT NULL,
    creado_en  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);