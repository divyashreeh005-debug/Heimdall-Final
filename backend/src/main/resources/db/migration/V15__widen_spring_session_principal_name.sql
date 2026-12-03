-- Spring Session's default schema defines PRINCIPAL_NAME as VARCHAR(100).
-- HeimdallUserPrincipal now implements java.security.Principal so getName()
-- returns the short e-mail address, but we widen the column defensively so
-- any future principal shape (or a very long e-mail) cannot break session
-- persistence with a DataIntegrityViolationException.
ALTER TABLE SPRING_SESSION
    ALTER COLUMN PRINCIPAL_NAME TYPE VARCHAR(255);