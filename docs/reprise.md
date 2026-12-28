# Reprendre le projet

Pour la prochaine personne, ou le prochain assistant, qui ouvre ce dépôt. Les règles de code sont dans
[CLAUDE.md](../CLAUDE.md), ce qui reste à faire dans [TODO.md](../TODO.md). À tenir à jour à la fin de chaque séance.

## Pour qui

Une grand-mère, puis la famille. Elle doit pouvoir trier sans rien régler ni comprendre Immich : une photo est toujours choisie
d'avance, un OK suffit. La personne qui mène le projet teste chaque version sur un Pixel sous GrapheneOS (Android 17), avec
une grande photothèque, et renvoie ses journaux.

## Où en est-on (28 décembre 2026, version de test 30)

- Tout est dans la demande de fusion n° 1, branche `claude/etape-1-simulation`. Rien n'est encore sur `main`, aucune version finale.
- La CI a tourné une première fois sur la version de test 27, sans erreur, en 14 minutes. Les minutes sont comptées : la relancer
  demande un accord explicite (`gh api -X POST repos/{owner}/{repo}/actions/workflows/ci.yml/dispatches -f ref=BRANCHE`).
- Essayé sur un vrai téléphone : connexion, tri, corbeille d'Immich, personnes rares, visiteurs.
- Pas encore essayé sur un vrai téléphone : le mode sans Immich (vérifié sur émulateur Android 15 : lecture, 7 photos à la
  corbeille, une reprise), l'autorisation du réseau local d'Android 17, l'affichage à l'horizontale, l'ordre des groupes
  prometteurs sur une grande photothèque.

## Décisions prises, et pourquoi

| Décision | Raison |
|---|---|
| Pas de LLM, pas de SDK Google, pas d'ONNX Runtime | Vie privée ; 29 Mo de moins avec un petit moteur maison (`faces`) |
| Corbeille active dès la connexion | Demandé ; l'essai sans effet reste possible en la coupant |
| Jamais de suppression définitive | Une erreur doit toujours pouvoir se reprendre |
| Étiquette « Florilège » sur les photos gardées | Seule mémoire du tri qui survit à une réinstallation ; ne jamais la renommer |
| Icône : la fleur d'Immich dans un cadre bleu | Choisie parmi les [maquettes](maquettes/README.md) |
| Réglage personnel des poids : non | Mesuré : 84,5 % → 85,0 %, pas la peine |
| Comparaison en famille : pas encore | À reprendre seulement si on le demande |
| Pas de détecteur de visages sans Immich | Refusé : un message prévient au moment de choisir ce mode (`NoFaces`) |
| Les doublons d'Immich servent au départ, pas au choix | Il en manque beaucoup et se trompe parfois : voir [moteur.md](moteur.md) |
| Bravo qui attend, « Résultats » dans les options, accueil inchangé, bouton « Corbeille » | Les quatre décisions de l'audit d'ergonomie (demande de fusion n° 2, documentation seule) |
| Toutes les photos d'une série sur sa carte, jusqu'à 9 | Décision E du deuxième audit d'ergonomie : l'OK jetait des photos jamais montrées |
| Deux pages de document ne vont jamais ensemble | Demandé ; deux pages différentes se ressemblent autant que deux photos de la même |
| Un écran avant chaque autorisation | Demandé, par transparence |

## En attente d'une réponse

- **Fusionner** la demande n° 1, après l'essai de la version 30 sur un vrai téléphone.

## Ensuite

1. Deuxième audit d'ergonomie, fait sur la version 30 ([audit-ux.md](audit-ux.md)) : points 39 à 42 avant de donner
   l'application, surtout le double appui dans une série ouverte. Puis les points 43 à 61.
2. Retours sur la version de test 30.
3. Fusion, dépôt public, clé de signature créée **par la personne, sur son ordinateur** ([release.md](release.md)). La vraie clé
   ne passe jamais par un assistant.
4. Deux versions de suite pour essayer la mise à jour automatique, puis donner l'application à la famille.

## Travailler sans téléphone

- Java 21 et le SDK Android (plateforme 37). Commandes dans CLAUDE.md. Compter 2 à 3 minutes pour tous les tests.
- Voir les écrans : `SCREENSHOT_DIR=/un/dossier ./gradlew :app:testDebugUnitTest --tests '*ScreensTest'` y écrit une image par
  `save(...)`. Les regarder après chaque changement visible, en clair, en sombre, à l'horizontale et sur tablette.
- Version à donner : augmenter `devBuild` dans `version.properties`, puis `./gradlew assembleDev`.
- Émulateur sans accélération matérielle : possible avec `ANDROID_I_WANT_MY_TCG=yes` et `-accel off`, mais environ 50 fois plus lent.
  Les captures d'écran y sont noires : lire l'écran avec `uiautomator dump`. Les photos poussées doivent avoir une date EXIF, sinon
  elles forment un seul grand groupe.
- Un vrai Immich d'essai : voir le README, « Tests sur un vrai Immich ». Jamais de suppression d'essai sur celui de quelqu'un.

## Lire un journal reçu

Les lignes `Florilege` : `12 compared, 4 found, 20000 listed, … 3 apart: CONTENT` se lit « 12 photos comparées, 4 séries trouvées,
20 000 photos connues, 3 paires voisines séparées par leur contenu ». Beaucoup de `0 found` de suite : la photothèque est déjà
triée à cet endroit, ou `isLikely` classe mal. Ne jamais mettre un journal ni des résultats reçus dans le dépôt.

## Pièges déjà rencontrés

- Android donne 256 Mo à l'application : au plus `PICTURES_IN_MEMORY` images décodées, et aucune liste de toutes les photos gardée.
- Une nouvelle installation ne connaît que les photos étiquetées. Elle a oublié les groupes comparés sans résultat.
- Le mode sans Immich utilise des adresses `content://` comme identifiants : au passage à Immich, seul le SHA-1 fait le lien.
- Une animation sans fin doit utiliser `withInfiniteAnimationFrameNanos`, sinon les tests n'en finissent pas.
- Les textes français au pluriel demandent `one`, `many` et `other`.
