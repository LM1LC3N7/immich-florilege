# Stratégie de test

Le but : ne jamais perdre une photo ni le travail de la personne, et rester utilisable par elle. Tout tourne sur
l'ordinateur, sans téléphone, en deux minutes environ.

| Niveau | Ce qui est vérifié | Où |
|---|---|---|
| Unités | Regroupement, choix, qualité, composition, adresses, versions | `engine`, `immich`, `ReleasesTest` |
| Fichiers | Relecture, ancienne version, écriture coupée, fichier abîmé | `AnswerStoreTest`, `PhotoLogTest`, `WaitingStoreTest` |
| Serveur | Chaque refus à la connexion, redirections, clé remplacée ; ordre de l'analyse | `ConnectorTest`, `SimulationTest` |
| Écrans | Gestes, retour, rotation, gros texte, petit écran, paysage, thème sombre | `ScreensTest` |
| Accessibilité | Noms lus et contraste, par les règles de Google | `ScreensTest` à chaque `save`, `AccessibilityProbeTest` |
| Aspect | 5 écrans comparés à des images de référence | `ReferenceTest`, `app/src/test/screenshots` |
| Parcours | De la connexion aux réponses, avec arrêt de l'application, sur Android 12 et 16 | `JourneyTest` |
| Téléphone | Rien ne part sans le même fichier dans la corbeille d'Immich ; refus, puis retour des deux côtés | `PhoneCopiesTest`, `JourneyTest`, émulateur (à la main) |
| Corbeille | Chaque façon de perdre une photo ; envoi coupé à chaque étape puis repris | `TrashTest`, `JourneyTest` |
| Vrai Immich | Clés, analyse réelle, corbeille et retour, étiquette (à la main) | `RealServerTest` |
| APK | Permissions, code de suivi, lint | `check-privacy.sh`, `lintRelease` |

## Règles
- Un défaut corrigé a son test, vu échouer sans la correction.
- Une vérification qui n'a jamais échoué ne prouve rien. Exemple : `enableAccessibilityChecks()` de Compose se
  désactive sous Robolectric et réussit toujours ; Roborazzi contourne cela.
- Peu d'images de référence, sans date qui change avec les années. Après un changement voulu :
  `./gradlew recordRoborazziDebug`, regarder les images, les valider avec le code.
- La couverture (`./gradlew koverHtmlReport`) montre les oublis ; ce n'est pas un objectif chiffré.
- Aucune photo de personne, aucun résultat d'utilisateur dans le dépôt.
- La version `debug` signale dans le journal le travail lent sur l'écran et les fichiers oubliés (StrictMode).

## Laissé de côté
- Parcours sur émulateur avec la version minifiée : à faire avant chaque release. Il manque ici l'accélération
  matérielle, et sur GitHub il coûterait des minutes à chaque passage.
- La taille des zones à toucher n'est pas vérifiée automatiquement : les boutons communs imposent 48 dp ou plus.
- Le chiffrement de la clé (`ConnectionStore`) dépend de la puce du téléphone : il n'a pas de test sur ordinateur.
- Mesures de performance (Macrobenchmark) : elles demandent un vrai téléphone.
