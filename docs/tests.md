# Stratégie de test

Le but : ne jamais perdre une photo ni le travail de la personne, et rester utilisable par elle. Tout tourne sur
l'ordinateur, sans téléphone, en deux minutes environ.

| Niveau | Ce qui est vérifié | Où |
|---|---|---|
| Unités | Regroupement, ordre des groupes, choix, qualité, composition, adresses, versions | `engine`, `immich`, `ReleasesTest` |
| Fichiers | Relecture, ancienne version, écriture coupée, fichier abîmé | `AnswerStoreTest`, `PhotoLogTest`, `WaitingStoreTest` |
| Serveur | Chaque refus à la connexion, redirections, clé remplacée ; ordre de l'analyse | `ConnectorTest`, `SimulationTest` |
| Écrans | Gestes, retour, rotation, gros texte, petit écran, paysage, thème sombre | `ScreensTest` |
| Grands écrans | Chaque écran sur téléphone couché, tablette debout et couchée ; bouton principal toujours visible | `ScreensTest` |
| Accessibilité | Noms lus et contraste, par les règles de Google | `ScreensTest` à chaque `save`, `AccessibilityProbeTest` |
| Aspect | 5 écrans comparés à des images de référence | `ReferenceTest`, `app/src/test/screenshots` |
| Parcours | De la connexion aux réponses, avec arrêt de l'application, sur Android 12 et 16 | `JourneyTest` |
| Téléphone | Rien ne part sans le même fichier dans la corbeille d'Immich ; refus, puis retour des deux côtés | `PhoneCopiesTest`, `JourneyTest`, émulateur (à la main) |
| Corbeille | Chaque façon de perdre une photo ; envoi coupé à chaque étape puis repris | `TrashTest`, `JourneyTest` |
| Sans Immich | Photo gardée disparue, favorite, refus d'Android, puis passage à Immich sans refaire le tri | `PhoneSourceTest`, `JourneyTest` |
| Chiffres dans Immich | Deux téléphones, réinstallation, photos plus anciennes, droit manquant | `FigureNotesTest`, `JourneyTest`, `RealServerTest` |
| En famille | Format, un seul commentaire par personne, album perdu, retrait | `FamilyTest`, `JourneyTest`, `RealServerTest` |
| Autorisations | Chacune expliquée avant d'être demandée ; refus, retrait dans les réglages | `ScreensTest`, `JourneyTest` |
| Vrai Immich | Clés, analyse réelle, corbeille et retour, étiquette (à la main) | `RealServerTest` |
| Signature | APK d'une autre application, d'une autre version ou débogable, changer de clé deux fois, mauvaise clé, secrets incomplets, GitHub muet | `test-signing.sh`, `ApkInstallerTest`, émulateur (à la main) |
| Scripts, workflows, secrets | Pièges du shell, sécurité des workflows, clé oubliée dans l'historique | `check-scripts.sh` (ShellCheck, actionlint, zizmor, Gitleaks) |
| Vidéos | Copies montrées avec celle qui reste, après comparaison des images ; vidéos illisibles, prises d'une même scène, « Bravo » après chaque OK et à la fin, un écran par trophée ; choix qui compte tout de suite et pour cette vidéo seule, bouton après 30 secondes ; partie animée d'une photo, caméra de porte, favorites ; lecture par morceaux, coupure, redirection refusée | `FilmCopiesTest`, `FilmTest`, `CleaningTest`, `TidyingTest`, `ScreensTest`, `RealServerTest` |
| Mois par mois, défi | Tout reste sans toucher, page d'avant, mois fini, défi sans corbeille, défi relevé | `TidyingTest`, `ChallengeTest`, `ScreensTest` |
| Petits visiteurs | Fréquence, saison, heure des rares, trajets, toucher, bouton jamais couvert, carnet | `VisitsTest`, `ScreensTest` |
| Saisons | Nord, sud, tropiques, fuseau inconnu, limites des mois | `SeasonTest` |
| Souvenirs | Choix du mois et des années, nombre de demandes, photo cachée puis reprise, lien avec et sans l'appli Immich | `MemoryTest`, `MemoriesTest`, `ImmichLinkTest`, `JourneyTest` |
| Pendant la charge | Proposée une fois ; téléphone déjà branché, puis débranché ; vidéos comparées, séries prêtes, rien d'envoyé ; téléphone chaud, serveur perdu, notification refusée, bouton « Arrêter » | `ChargingTest`, `JourneyTest` |
| Première recherche | Hors de l'application, une seule fois, une heure au plus ; arrêt avant le départ | `FirstSearchTest`, `JourneyTest` |
| APK | Permissions, code de suivi, lint | `check-privacy.sh`, `lintRelease` |

## Règles
- Un défaut corrigé a son test, vu échouer sans la correction.
- Une vérification qui n'a jamais échoué ne prouve rien. Exemple : `enableAccessibilityChecks()` de Compose se
  désactive sous Robolectric et réussit toujours ; Roborazzi contourne cela.
- Peu d'images de référence, sans date qui change avec les années. Après un changement voulu :
  `./gradlew recordRoborazziDebug`, regarder les images, les valider avec le code.
- Captures du README : `CAPTURES=1 ./gradlew :app:testDebugUnitTest --tests '*ReferenceTest.pictures*'` les refait dans
  `docs/captures`, après un changement visible de l'accueil, de la série, du plein écran ou du choix.
- Aucune photo de personne, aucun résultat d'utilisateur dans le dépôt.
- La version `debug` signale dans le journal le travail lent sur l'écran et les fichiers oubliés (StrictMode).

## Outils libres essayés

Aucun n'envoie le code ailleurs. Les quatre premiers tournent dans la CI, avec `scripts/ci/check-scripts.sh` (il faut Docker).

| Outil | Vérifie | Résultat du 27 décembre 2026 |
|---|---|---|
| ShellCheck | Scripts | Un piège corrigé |
| actionlint | Syntaxe des workflows | Rien |
| zizmor | Sécurité des workflows et de Dependabot | Jeton laissé sur le disque, mises à jour adoptées trop tôt : corrigés |
| Gitleaks | Secrets, dans tout l'historique | Rien |
| `semgrep --metrics=off --config p/kotlin --config p/secrets` | Failles courantes | SHA-1, imposé par Immich |
| API OSV sur les dépendances de la release | Failles connues | Rien sur 104 bibliothèques |
| `detekt` | Complexité du code Kotlin | Surtout du style ; pas retenu, ktlint et Lint suffisent |

## Sur un vrai Immich

Un serveur de test, jamais celui de quelqu'un. Créer un compte, le remplir avec `scripts/dev/fake-library.py URL EMAIL MOT_DE_PASSE`,
attendre la fin de l'analyse d'Immich, puis lancer `./gradlew :immich:test` avec `IMMICH_TEST_URL`, `IMMICH_TEST_EMAIL` et
`IMMICH_TEST_PASSWORD`.

**SSO** : lancer `scripts/dev/fake-sso.py`, puis dans les réglages de cet Immich activer OAuth vers son adresse, autoriser les demandes
en http et couper la connexion par mot de passe. `IMMICH_TEST_SSO_URL` donne alors l'adresse d'Immich à `RealServerTest`. Le navigateur
lui-même (Auth Tab) ne s'essaie que sur un téléphone.

## Laissé de côté
- Parcours sur émulateur avec la version minifiée : à faire avant chaque release. Il manque ici l'accélération
  matérielle, et sur GitHub il coûterait des minutes à chaque passage.
- La taille des zones à toucher n'est pas vérifiée automatiquement : les boutons communs imposent 48 dp ou plus.
- Le chiffrement de la clé (`ConnectionStore`) dépend de la puce du téléphone : il n'a pas de test sur ordinateur.
- Mesures de performance (Macrobenchmark) : elles demandent un vrai téléphone.
