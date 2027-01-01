# Reprendre le projet

Pour la prochaine personne, ou le prochain assistant, qui ouvre ce dépôt. Les règles de code sont dans
[CLAUDE.md](../CLAUDE.md), ce qui reste à faire dans [TODO.md](../TODO.md). À tenir à jour à la fin de chaque séance.

## Pour qui

Une grand-mère, puis la famille. Elle doit pouvoir trier sans rien régler ni comprendre Immich : une photo est toujours choisie
d'avance, un OK suffit. La personne qui mène le projet teste chaque version sur un Pixel sous GrapheneOS (Android 17), avec
une grande photothèque, et renvoie ses journaux.

## Où en est-on (1er janvier 2027, version 0.7.10 publiée)

- `main` contient tout, version web comprise. Rien n'attend dans une autre branche.
- 0.7.10, publiée pour tous : les dernières séries se valident même pendant la recherche.
- 0.7.9 : un écran propose la préparation pendant la charge, qui commence une minute après avoir quitté l'application, téléphone branché. Notification vue par la personne sur son téléphone ; une nuit entière reste à confirmer.
- 0.7.8, publiée pour tous : préparation pendant la charge, photos en double mêlées aux séries, badge des OK d'affilée, place devant le regard, même note pour une même image.
- 0.7.7 : publiée pour tous. Une photo mise à la corbeille juste avant une coupure est comptée et montrée.
- 0.7.6 : installée et approuvée par la personne. Vidéos à comparer validées une par une, bouton après 30 secondes, recherche qui ne s'arrête plus ; défi du jour relevé
  qui dit ce qui a été réussi (demandés après l'essai de la 0.7.5).
- 0.7.5 : installée et approuvée par la personne. Un écran pour chaque trophée gagné, et un « Bravo » après chaque OK des vidéos, du ménage et des mois (demandés après l'essai de la 0.7.4).
- 0.7.4 : approuvée par la personne et proposée à tous. Trophées des vidéos, et première page des vidéos en double plus rapide (demandés après l'essai de la 0.7.3).
- 0.7.3 : pré-version, essayée et approuvée par la personne sur sa photothèque. Elle avait vu de fausses copies de vidéos avec la 0.7.2, et rien ne fêtait la fin du ménage : des images des deux vidéos sont
  maintenant comparées ([moteur.md](moteur.md)), « Vidéos très proches » est nouveau, et la fin est un « Bravo ».
- 0.7.2 : publiée pour tous dès le départ, à la demande de la personne. Vidéos en double montrées avec toutes leurs versions, détails du fichier
  en plein écran, parties animées des photos écartées des vidéos très courtes.
- 0.7.1 : proposée à tous par la personne, comme la 0.7.0. Elle contient tout ce qui précède ; 0.6.2, 0.6.3 et 0.6.4 sont restées des
  pré-versions, sans conséquence.
- 0.6.4 : la version web ([web.md](web.md)) a rejoint `main`, construite par la CI avec les fichiers d'Android. Elle met à la corbeille
  avec le code d'Android ; sur GitHub Pages, elle ne fait que lire. Bonne sur un ordinateur, très lente sur Android quand le JIT est coupé (GrapheneOS). **Jamais essayée sur un vrai iPhone.** GitHub Pages est prêt, mais
  la personne doit l'activer.
- 0.7.0 : vidéos, mois par mois, défi du jour. Ce qui a été cherché, repris ou laissé de côté est dans [recherche.md](recherche.md). Essayé
  sur un Immich 4.0.1 de test avec quatre vidéos fabriquées, et sur émulateur (Android 15) : lecture, pause, copie mise à la corbeille puis
  reprise. **La lecture d'une vidéo reste à essayer sur un vrai téléphone.** Les duels de la 0.6.3 sont retirés (peu pratiques sur un téléphone).
- 0.7.1 : la famille sur l'accueil, et l'album rejoint tout seul (demandé après l'essai de la 0.7.0 : on ne voyait pas assez les autres).
  Essayé sur de vrais téléphones, à deux comptes : la carte, les scores et l'album rejoint. Se retirer n'a pas encore été essayé.
- Accord donné le 29 décembre : lancer la CI, fusionner si tout est vert, publier sans attendre, puis un message par version avec les
  essais à faire. Depuis le 30 décembre, publier **pour tout le monde**, sauf demande contraire ; en pré-version seulement une nouvelle
  fonction qui risque de manquer de finition ou de tests. Proposer une pré-version à tous reste un geste de la personne.
- La clé de signature existe : la personne l'a créée sur son ordinateur avec `scripts/release/setup-signing.sh`, qui l'a envoyée à
  GitHub (environnement `release`). **Ne pas en créer une autre** : le script refuse, et `--lost` obligerait tout le monde à
  désinstaller. Le dépôt est public, et s'appelle `immich-florilege` (avant : `immich-tri`, nom à ne jamais réutiliser).
- 0.6.0 : saisons, souvenirs du mois et lien vers Immich, photos pense-bête, geste de retour. Rien de
  tout cela n'a été essayé sur un vrai téléphone. La recherche des pense-bête l'a été sur un vrai Immich 4.0.1, avec des photos publiques.
- Les branches fusionnées sont supprimées par GitHub.
- Ce que chaque version a changé est dans [CHANGELOG.md](../CHANGELOG.md).
- La CI prend environ 5 min 30. La lancer sur une demande requiert un accord
  explicite (`gh api -X POST repos/{owner}/{repo}/actions/workflows/ci.yml/dispatches -f ref=BRANCHE`). Elle ne part pas sur un brouillon.
- Essayé sur un vrai téléphone : connexion (SSO compris), tri, corbeille d'Immich, mise à jour depuis l'application, personnes rares,
  visiteurs. La version de test 32 y est jugée bonne.
- Pas encore essayé sur un vrai téléphone : le mode sans Immich (vérifié sur émulateur Android 15 : lecture, 7 photos à la
  corbeille, une reprise), l'autorisation du réseau local d'Android 17, l'affichage à l'horizontale, l'ordre des groupes
  prometteurs sur une grande photothèque.

## Décisions prises, et pourquoi

| Décision | Raison |
|---|---|
| Pas de LLM, pas de SDK Google, pas d'ONNX Runtime | Vie privée ; 29 Mo de moins avec un petit moteur maison (`faces`) |
| SSO dans un Auth Tab, avec l'adresse de retour de l'appli Immich | Rien à régler dans le service ; le navigateur rend la réponse à Florilège, pas à l'appli Immich |
| Corbeille active dès la connexion | Demandé ; l'essai sans effet reste possible en la coupant |
| Jamais de suppression définitive | Une erreur doit toujours pouvoir se reprendre |
| Étiquette « Florilège » sur les photos gardées | Seule mémoire du tri qui survit à une réinstallation ; ne jamais la renommer |
| Icône : deux photos et un bouquet, sur fond jaune ([logo](logo/)) | Proposée par la personne ; la fleur d'Immich, une marque, n'y est plus |
| Réglage personnel des poids : non | Mesuré sur 207 séries : 84,5 % → 85,0 % de bons choix, pas la peine |
| Comparaison en famille par des commentaires d'album | Demandé, sans autre serveur. Immich les montre tels quels à qui n'a pas l'application ; l'album est choisi par la personne, ou reconnu à un score ou au nom de l'application ; jamais créé |
| Chiffres dans les métadonnées de trois photos | Immich n'a aucun espace par utilisateur. Un album ou une étiquette de plus se verrait ; les métadonnées, non |
| Pas d'avertissement pour une photo animée non gardée | Décision de la personne : si elle la retire, c'est voulu |
| Pas de détecteur de visages sans Immich | Refusé : un message prévient au moment de choisir ce mode (`NoFaces`) |
| Les doublons d'Immich servent au départ, pas au choix | Il en manque beaucoup et se trompe parfois : voir [moteur.md](moteur.md) |
| Bravo qui attend, « Résultats » dans les options, accueil inchangé, bouton « Corbeille » | Décisions de l'[audit d'ergonomie](audit-ux.md) |
| ONNX Runtime des tests reste en 1.28 | La suite contient la télémétrie de Microsoft ; Dependabot ne la propose plus |
| Toutes les photos d'une série sur sa carte, à glisser et en petit | Décision E du même audit (l'OK jetait des photos jamais montrées), puis essai avec une personne qui découvre |
| L'adresse d'abord, « Surprise » par défaut, pas de bouton « Zoomer » | Demandé après cet essai |
| Deux pages de document ne vont jamais ensemble | Demandé ; deux pages différentes se ressemblent autant que deux photos de la même |
| La première recherche continue hors de l'application | Demandé ; service au premier plan (`FirstSearch`), une seule fois |
| Le reste se prépare pendant la charge | Demandé, sans faire chauffer le téléphone : une moitié du temps en pause, arrêt à 38 °C. `JobScheduler` d'Android, sans dépendance ni réveil ; déjà branché, elle part une minute après avoir quitté l'application, sans attendre qu'Android déclare la charge (1 % gagné, puis 15 minutes) ; après un redémarrage, il faut rouvrir l'application une fois (l'autorisation de démarrer avec le téléphone n'est pas demandée) |
| Un écran propose la préparation pendant la charge, une seule fois | Signalé à l'essai de la 0.7.8 : rien ne la proposait, et rien ne disait si elle avait eu lieu |
| Une ou deux séries se valident aussi pendant la recherche, après 5 secondes | Demandé : le jour où il n'en reste que quelques-unes, personne ne doit attendre la fin de la recherche. Avant 5 secondes, les suivantes arrivent le plus souvent, et un seul OK suffit |
| « Voir le choix de l'application » au-dessus des photos, sous elles avec un très grand texte | Signalé : on ne le trouvait plus. Il manquait aux versions d'une même photo, et le détail ouvert le poussait hors de l'écran. Avec un très grand texte, les photos ont besoin de la place |
| Les photos en double se cherchent aussi parmi les photos triées | Signalé : une copie de 96 ko gardée, puis l'original de 1,5 Mo, daté d'un autre jour, proposé bien plus tard. Mêlées aux séries à sa demande, plutôt qu'une partie du ménage : une chose de moins à ouvrir |
| Une notification silencieuse et « Arrêter » pour tout travail hors de l'application | Demandé. Sans l'autorisation de notifier, rien n'est préparé pendant la charge |
| `https` sauf si `http://` est écrit | Demandé. `http://` vers un nom public reste refusé : le mot de passe passerait en clair |
| « Annuler le dernier OK » quitte l'accueil | Demandé ; il est en haut de la « Corbeille » et sur le bravo |
| « Voir dans Immich » ouvre la photo, pas la chronologie | L'appli Immich 4.0.1 n'a pas de lien vers une date ; sans elle, la page web s'ouvre bien dans la chronologie |
| Les feuilles d'automne ont leurs couleurs, pas celles du téléphone | Des feuilles bleues ne disent rien de l'automne |
| Un écran avant chaque autorisation | Demandé, par transparence |
| iPhone : une page web, pas une application | Ni iPhone, ni Mac, ni abonnement Apple ; les écrans d'Android servent tels quels |
| Rust pour les visages du web seulement | 6 à 7 fois plus rapide que Kotlin/Wasm. Sur Android le gain serait faible, contre une bibliothèque native |

## Ensuite

Dans l'ordre de [TODO.md](../TODO.md) :

1. « Avant de donner l'application aux proches » : surtout des essais sur de vraies photos et un vrai téléphone, par la personne.
2. Donner l'application à la famille.
3. « Avant de l'annoncer à la communauté ». Le nom et la phrase sur l'IA sont des décisions de la personne.
4. `TriViewModel` est découpé (une classe par travail, voir CLAUDE.md). Ne pas y remettre ce qui a déjà sa classe.

La vraie clé de signature ne passe jamais par un assistant.

## Travailler sans téléphone

- Java 21 et le SDK Android (plateforme 37). Commandes dans CLAUDE.md. Compter 2 à 3 minutes pour tous les tests.
- Voir les écrans : `SCREENSHOT_DIR=/un/dossier ./gradlew :app:testDebugUnitTest --tests '*ScreensTest'` y écrit une image par
  `save(...)`. Les regarder après chaque changement visible, en clair, en sombre, à l'horizontale et sur tablette.
- Version à donner : augmenter `devBuild` dans `version.properties`, puis `./gradlew assembleDev`.
- Émulateur sans accélération matérielle : possible avec `ANDROID_I_WANT_MY_TCG=yes` et `-accel off`, mais environ 50 fois plus lent.
  Les captures d'écran y sont noires : lire l'écran avec `uiautomator dump`. Les photos poussées doivent avoir une date EXIF, sinon
  elles forment un seul grand groupe.
- Un vrai Immich d'essai : voir [tests.md](tests.md), « Sur un vrai Immich ». Jamais de suppression d'essai sur celui de quelqu'un.

## Lire un journal reçu

Le trouver sous GrapheneOS : appui long sur l'icône > Infos sur l'appli > Afficher les journaux. Seules les lignes `Florilege` sont
sans adresse, nom ni photo ; les autres viennent d'Android, à relire avant de les partager.

Les lignes `Florilege` : `12 compared, 4 found, 20000 listed, … 3 apart: CONTENT` se lit « 12 photos comparées, 4 séries trouvées,
20 000 photos connues, 3 paires voisines séparées par leur contenu ». Beaucoup de `0 found` de suite : la photothèque est déjà
triée à cet endroit, ou `isLikely` classe mal. Ne jamais mettre un journal ni des résultats reçus dans le dépôt.

## Pièges déjà rencontrés

- Android donne 256 Mo à l'application : au plus `PICTURES_IN_MEMORY` images décodées, et aucune liste de toutes les photos gardée.
- Une nouvelle installation ne connaît que les photos étiquetées. Elle a oublié les groupes comparés sans résultat.
- Le mode sans Immich utilise des adresses `content://` comme identifiants : au passage à Immich, seul le SHA-1 fait le lien.
- Une animation sans fin doit utiliser `withInfiniteAnimationFrameNanos`, sinon les tests n'en finissent pas.
- Les textes français au pluriel demandent `one`, `many` et `other`.
