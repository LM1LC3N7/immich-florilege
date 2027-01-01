# Journal des versions

## [Unreleased]

## [0.7.11] - 2027-01-01

### Corrigé
- « Voir le choix de l'application » manquait sur les séries « La même photo, en plusieurs versions », mêlées au tri depuis la 0.7.8. L'option
  « Toujours afficher pourquoi une photo est gardée » y compte aussi.
- Ce bouton est au-dessus des photos : en dessous, le détail ouvert le poussait hors de l'écran, et on ne trouvait plus comment le cacher.

## [0.7.10] - 2026-12-31

### Corrigé
- Fin du tri : avec une ou deux séries trouvées, il fallait attendre la troisième, ou la fin de la recherche, pour pouvoir valider. Après 5 secondes,
  le bouton « OK » apparaît pour celles qui sont là, et la recherche continue. On peut trier jusqu'à la toute dernière série.

## [0.7.9] - 2026-12-30

### Ajouté
- Préparation pendant la charge : un écran la propose, une seule fois, à l'accueil, après les premières séries triées. Avant, il fallait la
  trouver dans les options, et elle s'activait sans rien dire si les notifications étaient déjà autorisées. Sans un « Continuer », rien ne se fait.
- Options : quand la préparation commence, et la dernière (« Dernière préparation : il y a 5 minutes. 57 séries prêtes »).

### Modifié
- Préparation pendant la charge : le téléphone déjà branché, elle commence environ une minute après avoir quitté l'application. Android attendait
  d'avoir gagné 1 % de batterie, puis 15 minutes. Elle s'arrête toujours dès que le téléphone est débranché.

## [0.7.8] - 2026-12-30

### Ajouté
- Préparation pendant la charge : l'application fermée et le téléphone en charge, en Wi-Fi, les vidéos sont comparées et jusqu'à 20 écrans
  de séries se préparent. Rien ne va à la corbeille. Une moitié du temps est une pause, et tout s'arrête tant que le téléphone est chaud
  (38 °C pour la batterie, reprise à 36 °C). À couper dans les options, « Préparer la suite pendant la charge ».
- Photos en double : la même photo en deux qualités ou à deux dates (reçue par message, exportée, compressée) est cherchée une fois par jour
  dans toute la photothèque, y compris parmi les photos déjà triées. Elle arrive dans les séries à trier, mêlée aux autres : une série sur
  cinq au plus. La meilleure version reste, et prend la place de l'autre dans ses albums.
- Composition : une tête tournée doit avoir plus de place devant le regard que derrière.
- Tout ce qui se fait hors de l'application a une notification silencieuse, avec un bouton « Arrêter ». La toute première préparation aussi.

### Modifié
- Après un OK, le petit « 4 OK d'affilée » devient un badge à côté du « Bravo » : « 🔥 4 d'affilée ! », avec deux flammes dès 5 et trois dès 10.
- Copies d'une photo : un fichier au moins trois fois plus léger est reconnu comme une copie, même à la même taille. Un fichier trop compressé
  n'est plus choisi comme la meilleure version, même s'il est plus grand ou favori ; une favorite reste toujours.
- « Gardée : elle est dans l'album « Noël 2023 » » : le nom de l'album est donné.
- « Voir le choix de l'application » : la composition ne montre plus une note sur 100, prise pour un compliment, mais « aucun défaut net » ou
  « pourrait être mieux ». Seuls des défauts sont cherchés, pas la beauté.
- Vidéos en double : une paire reconnue n'est pas comparée une deuxième fois à l'ouverture suivante.

### Corrigé
- La même photo en deux fichiers avait parfois deux notes (87 et 99) : Immich y avait vu des visages différents. Les deux ont maintenant les mêmes.
- Deux fichiers de même nom d'appareil (`DSC_0110`), de même taille et de même image sont reconnus comme une seule photo, même avec une autre date.
- Application fermée à l'instant où la toute première recherche se termine : sa notification restait, et la préparation pendant la charge attendait
  sans fin.
- Changer l'ordre du tri juste après un OK pouvait ramener des séries déjà validées, le temps que le téléphone écrive son fichier.

## [0.7.7] - 2026-12-30

### Corrigé
- Corbeille : si la connexion coupait juste après l'envoi, la photo y était bien, mais n'était ni comptée ni montrée dans « Corbeille ».

## [0.7.6] - 2026-12-30

### Ajouté
- Le défi du jour réussi a son écran : « Défi du jour relevé ! », avec ce qui a été fait (par exemple « 82 Mo de place gagnés aujourd'hui »).

### Modifié
- Vidéos en double et très proches : « Garder ce choix » compte tout de suite, pour cette vidéo seule, puis montre la suivante. Le « Bravo »
  vient quand la page est finie, et « Revenir sur le dernier choix » annule.
- Vidéos en double et très proches : la recherche ne s'arrête plus pendant que l'on choisit, tant que l'on reste sur cette page. L'écran reste
  allumé pendant ce temps, 10 minutes au plus sans réponse : éteint, il arrêtait la recherche.

### Corrigé
- Vidéos en double et très proches : avec une ou deux vidéos trouvées et une recherche longue, rien ne permettait de valider. Le bouton
  apparaît maintenant au bout de 30 secondes, avec ce qui est déjà trouvé.
- Accueil : le défi du jour relevé dit ce qui a été réussi. Il ne mène plus aux vidéos ou au ménage, où il n'y avait plus rien à faire.

## [0.7.5] - 2026-12-30

### Ajouté
- Un trophée gagné a son écran : « Bravo, nouveau trophée gagné ! », en grand, avec ses confettis. Partout, et un par un s'il y en a plusieurs.
- Vidéos, ménage, mois par mois : un « Bravo » après chaque OK, comme pour les photos, avec le nombre de pages qui restent et le retour à l'accueil.

### Modifié
- Après un OK, « Ça suffit pour l'instant » s'appelle « Revenir à l'accueil », comme à la fin.

## [0.7.4] - 2026-12-30

### Ajouté
- Quatre trophées pour les vidéos : 10 puis 100 vidéos triées, 10 doubles en moins, 1 Go gagné. Les vidéos déjà triées comptent.
- Vidéos, ménage, mois par mois : l'écran de fin a un bouton « Revenir à l'accueil ». Il ne menait qu'aux autres vidéos ou au reste du ménage.

### Modifié
- Vidéos en double et vidéos très proches : la première page n'attend plus que 3 vidéos trouvées, au lieu de 6. Les suivantes en montrent
  jusqu'à 6, déjà cherchées pendant que l'on regarde.
- Vidéos en double : les deux vidéos à comparer sont lues en même temps, et non plus l'une après l'autre.

## [0.7.3] - 2026-12-30

### Ajouté
- « Vidéos très proches » : plusieurs prises de la même scène, côte à côte. Tout reste, sauf ce que l'on touche.
- Vidéos, ménage, mois par mois : un « Bravo » à la fin, avec ce qui a été trié, la place gagnée et les trophées. Un trophée ou un objectif
  atteint en chemin est fêté tout de suite. Avant, ils comptaient, mais rien ne le disait.

### Modifié
- Vidéos en double : l'application part de ce qu'Immich a trouvé et de ses propres indices, puis compare trois images prises aux mêmes
  instants dans les deux vidéos. Une partie des vidéos est lue pour cela, sans rien écrire sur le téléphone : la recherche est plus longue.

### Corrigé
- Des vidéos différentes, de même durée et à la vignette semblable, étaient prises pour des copies.

## [0.7.2] - 2026-12-30

### Ajouté
- Plein écran, photos et vidéos : un bouton « i » montre les détails du fichier (date et heure, dimensions, poids, appareil, albums, nom). Il
  reste ouvert d'une photo à l'autre, pour comparer.

### Modifié
- Vidéos en double : chaque vidéo est montrée avec toutes ses versions, comme une série de photos. On voit celle qui reste, les copies, et
  pour chacune la durée, les dimensions et le poids. « Comparer » les met côte à côte, avec leurs albums. Avant, seule la copie était montrée.
- Les autres vidéos sont montrées plus grandes, avec leurs dimensions et leur date.

### Corrigé
- Vidéos très courtes : la partie animée d'une photo (iPhone, Pixel), quand Immich ne l'a pas reliée à sa photo, n'est plus proposée.

### Sécurité
- Version web à côté d'Immich : nginx 1.30.9, image officielle, toujours sans droits d'administrateur. L'ancienne image n'était plus mise à
  jour depuis octobre. À relancer avec `docker compose up -d`, ou en refaisant l'image.

## [0.7.1] - 2026-12-30

### Ajouté
- « En famille », sur l'accueil : qui a trié cette semaine, sous le grand chiffre. Toucher l'un ou l'autre ouvre les scores de chacun et les
  trophées, sur le même écran.

### Modifié
- « En famille » : l'application rejoint seule l'album partagé où quelqu'un montre déjà ses chiffres, ou dont le nom contient « Florilège ».
  Elle le dit sur l'accueil, avec un bouton pour se retirer. Qui s'est retiré n'est jamais remis. Les autres albums restent au choix.

## [0.7.0] - 2026-12-30

### Ajouté
- Vidéos : les copies faites par une messagerie, les vidéos très courtes, les vieux enregistrements d'écran, celles reçues par message et les
  plus lourdes. On lance une vidéo avant de décider, et la meilleure version d'une copie reste toujours.
- Mois par mois : revoir les photos d'un mois. Tout reste, sauf ce que l'on touche. Un mois fini est coché, et fêté.
- Le défi du jour, sur l'accueil : une petite chose à faire, différente chaque jour. Le sauter n'enlève rien. Quatre nouveaux trophées.
- `docs/recherche.md` : ce que propose Immich, ce que demandent les gens, et ce que l'application en fait.

### Modifié
- Recherche d'un album : un champ rond, plus discret, avec un bouton pour l'effacer.
- « En famille » : un champ de recherche quand il y a beaucoup d'albums partagés, et celui qui s'appelle « Florilège » ou « Stats » en premier.

### Retiré
- Duels : sur un téléphone, deux photos côte à côte sont trop petites. Le plein écran, où l'on glisse d'une photo à l'autre, compare mieux.

## [0.6.4] - 2026-12-30

### Ajouté
- Version web, à l'essai, pour iPhone, ordinateur et Android : les mêmes écrans dans le navigateur, faits avec les mêmes fichiers que
  l'application. À côté d'Immich, elle met à la corbeille comme elle ; sur GitHub Pages, où l'on écrit l'adresse de son
  Immich, elle montre seulement ce qui serait gardé (voir `docs/web.md`). Pas encore essayée sur un vrai iPhone. L'application Android ne change pas.

## [0.6.3] - 2026-12-29

### Ajouté
- Duels : quand plusieurs photos se valent, « Choisir en duel » les montre deux par deux. On touche celle que l'on préfère, ou l'on garde les
  deux. Rien ne change avant le dernier choix.
- Ménage : les photos de parking couvert, même sans numéro écrit ; et les images reçues par message (blagues, vœux) qui portent un peu de
  texte, sauf quand il parle de la famille.
- Trois visiteurs rares, environ une visite sur douze : un renard, une montgolfière en journée, une chouette la nuit.

## [0.6.2] - 2026-12-29

### Ajouté
- Vos chiffres (photos triées, place gagnée, trophées, jours de suite) sont aussi gardés dans Immich : ils reviennent si l'application est
  réinstallée, et s'ajoutent quand on trie sur deux téléphones. Il faut se reconnecter une fois, depuis l'accueil.
- « En famille », dans les trophées : chacun peut montrer ses chiffres aux autres, en commentaire d'un album Immich déjà partagé. Rien n'est
  écrit sans accord, et l'on peut tout retirer.
- README : comment le projet est fait avec une IA, et ce qui limite les erreurs.

## [0.6.1] - 2026-12-29

### Modifié
- Comparaison des photos : l'image n'est plus lue qu'une fois au lieu de dix. Ce calcul prend environ deux fois moins de temps, donc moins de
  batterie, et les photos proposées sont exactement les mêmes.

## [0.6.0] - 2026-12-29

### Ajouté
- Bravo : selon la saison, des pétales, des graines, des feuilles mortes ou des flocons à la place des confettis. L'application ne
  demande pas où l'on est : le fuseau horaire suffit. Sous les tropiques, rien ne change.
- Petits visiteurs de saison : une hirondelle, un crabe, un écureuil et un rouge-gorge, qui reviennent chaque année.
- Accueil : « Juin, au fil des ans », trois photos du mois, d'années différentes. Une photo touchée s'agrandit, avec sa date, son lieu et
  « Voir dans Immich ». « Ne plus montrer cette photo » écarte un souvenir pénible.
- L'écran suit le geste de retour du téléphone, à partir d'Android 16.
- Ménage : photos pense-bête de plus de six mois (étiquettes, écrans, places de parking, tableaux), trouvées par la recherche
  d'Immich. Dans le doute, la photo n'est pas montrée.

## [0.5.1] - 2026-12-29

### Modifié
- Petits visiteurs : le premier arrive dès l'accueil ou au deuxième OK, tout de suite et sans traîner, puis ils viennent un peu plus souvent
  jusqu'à en avoir rencontré trois.

### Corrigé
- Petits visiteurs : celui de la première ouverture se perdait au moment de la connexion.

## [0.5.0] - 2026-12-29

Après un essai avec une personne qui découvre l'application.

### Ajouté
- Séries : les photos d'une série se glissent dans sa carte. Les toucher les ouvre en plein écran, où l'on choisit.
- Séries : bouton « Comparer les 3 photos », pour les voir côte à côte.
- Plein écran : un trait sépare deux séries quand on glisse de l'une à l'autre.

### Modifié
- Première ouverture : l'adresse d'Immich d'abord, puis seulement la connexion que cet Immich accepte. Sans serveur : « Je n'ai pas de
  serveur Immich », sous l'adresse.
- Plein écran : un seul bouton « Gardée / Corbeille », qui glisse d'un côté à l'autre quand on le touche.
- Plein écran : boutons sombres, même de jour, pour laisser la place à la photo.
- L'ordre « Surprise » est celui de départ. Un ordre déjà choisi dans les options ne change pas.

### Retiré
- Plein écran : le bouton « Zoomer ». Pincer ou toucher deux fois agrandit toujours.

## [0.4.0] - 2026-12-28

### Ajouté
- Connexion par SSO (OAuth), pour les Immich sans mot de passe : la page habituelle s'ouvre dans le navigateur, et l'application ne voit
  jamais le mot de passe.

### Corrigé
- Quand Immich n'accepte pas les mots de passe, l'application le dit, au lieu d'annoncer un mot de passe incorrect.

## [0.3.2] - 2026-12-28

### Modifié
- Deux photos presque identiques dans des albums différents : une seule est gardée, et elle est mise dans les deux albums.
- Une photo reste si l'un de ses albums, par exemple celui de quelqu'un d'autre, n'accepte pas la photo gardée.

### Documentation
- README : raccourci pour installer et suivre l'application avec Obtainium.

## [0.3.1] - 2026-12-28

### Modifié
- Accueil : l'application salue par le prénom seul. Le nom complet reste dans les options.
- Accueil et récompense : dans l'anneau, la partie faite ressort, et non plus ce qui reste.
- Série : « 4 séries pas encore vues » au lieu de « Encore 4 séries plus bas », trompeur une fois remonté en haut.

### Documentation
- Captures d'écran dans le README, avec des photos de la NASA.

## [0.3.0] - 2026-12-28

### Ajouté
- Options : « Signaler un problème » ouvre la page de GitHub dans le navigateur.
- README en anglais, version française dans `docs/fr.md`. Formulaire de signalement dans les deux langues.
- Le fichier des résultats dit où l'application s'est arrêtée la dernière fois : l'endroit du programme, jamais le message de
  l'erreur. Il ne part que si on l'envoie, et la trace est effacée ensuite.

### Modifié
- Nouvelle icône : deux photos et un bouquet. La fleur d'Immich n'y est plus.
- Le dépôt s'appelle `immich-florilege`. Les versions déjà installées suivent la redirection de GitHub.
- Release : l'APK signé est compilé sur une machine sans test ni cache, puis vérifié (application, version, débogage) avant la
  signature.
- L'application ne demande plus de police d'emojis à Play Services au démarrage.
- Chaque dépendance est vérifiée par son empreinte SHA-256. Kover, MockWebServer et le portail de plugins Gradle sont retirés.
- Textes des licences Apache 2.0 et MIT (ThumbHash) joints au dépôt.

### Corrigé
- Connexion : un certificat que le téléphone ne reconnaît pas a son propre message, au lieu de « Impossible de joindre ».
- Une photo avec une légende est toujours gardée, comme une favorite.
- Une photo rangée dans une pile d'Immich n'est plus jamais proposée ni mise à la corbeille : la recherche ne la signalait pas.

## [0.2.1] - 2026-12-28

## [0.2.0] - 2026-12-28

### Ajouté
- Première préparation : elle continue quand on quitte l'application, une heure au plus, et peut prévenir quand c'est prêt. Les
  séries suivantes se préparent pendant le tri, comme avant.
- Une adresse de la maison qui ne répond pas en `https` : le message dit d'écrire `http://` devant.
- Une série montre toutes ses photos sur sa carte, jusqu'à 9 ; au-delà, un bouton « Voir les 14 photos ». L'OK ne concerne plus de
  photo jamais montrée.
- Double appui : le deuxième ne compte plus quand autre chose est arrivé sous le doigt, sur tous les écrans et les questions.
- La recherche d'album ignore les accents : « mamie noel » trouve « Noël chez Mamie ».
- Ce qui n'allait pas sans un mot est dit : champ oublié à la connexion, albums illisibles, album supprimé dans Immich, téléphone
  plein, réglages qui ne s'ouvrent pas, annulation bientôt impossible, séries mises de côté.
- Corbeille en panne : « Demander de l'aide » au lieu des options. Sans l'autorisation des photos : « Passer à Immich » et l'aide.
- « Encore 10 séries plus bas » même quand aucune n'est encore bien visible.
- Bouton principal toujours en bas ; retour de la photo agrandie en haut à gauche, comme partout ; mots plus simples.
- Les pages d'un document ne sont plus proposées au tri, même quand elles se ressemblent beaucoup : chaque page est gardée.
- « Que trier ? » : toutes les années, avec leur nombre de photos, une image par album et une recherche.
- Dans une série : ce que l'on trie, « Série 1 sur 10 » sur chaque carte, « Encore 8 séries plus bas », et une pastille « À vérifier »
  quand deux photos se valent. Une petite corbeille marque les photos qui partent ; les photos en hauteur sont montrées entières.
- Options : le compte et l'adresse, un titre par partie, et « Demander de l'aide » à un proche.
- Le dernier OK de la journée s'annule même après avoir fermé l'application.
- « Annuler le dernier OK » sur le bravo et en haut de la corbeille, en plus des séries. L'accueil a un bouton de moins.
- Bouton « Corbeille » sur l'accueil : la photo s'agrandit avant d'être reprise. Il remplace « Dernières photos écartées ».
- Un retour visible pendant l'attente, sans connexion, à la fin du tri ou d'un album, et à la connexion.
- « Comment l'application choisit », depuis l'accueil et les options : comment les photos sont rapprochées, comparées et notées.
- Départ plus rapide avec Immich : les photos qu'il tient pour semblables sont comparées d'abord, sans attendre la liste.
- Une photo dont seules les couleurs ont été retouchées est retrouvée à une autre date, si Immich la reconnaît aussi.
- Ménage : une attente animée, comme pour le tri.
- Sans Immich : l'application trie les photos du téléphone seul, avec la corbeille d'Android. On peut passer à Immich plus tard
  dans les options, sans refaire le tri. Un message prévient d'abord que les visages ne sont pas pris en charge dans ce mode.
- Un écran explique chaque autorisation avant la question d'Android, et ce qui marche encore si l'on refuse.
- Android 17 : l'autorisation de joindre un Immich à la maison est demandée ; sans elle, il ne répondait pas.
- Téléphone à l'horizontale et tablettes : boutons à côté des photos, plusieurs séries de front, accueil en deux colonnes.
- L'attente dit pourquoi elle dure quand rien n'est trouvé.
- Les maquettes de l'habillage et de l'icône sont dans `docs/maquettes`.
- L'écran d'attente montre un tri en petit, avec les petits visiteurs, et le nombre de photos déjà regardées.
- Six petits visiteurs traversent parfois l'écran, répondent quand on les touche et remplissent un carnet des visiteurs.
- La corbeille d'Immich est active dès la connexion ; un interrupteur permet de seulement essayer.
- Les versions de test affichent leur numéro dans les options.
- L'application s'appelle Florilège. L'étiquette « Tri photos » des versions d'essai reste reconnue dans Immich.
- Changement de clé de signature sans réinstaller l'application (`scripts/release/rotate-signing.sh`), et procédure en cas de
  clé volée ou perdue. La compilation des releases n'a plus accès à la clé.
- La CI vérifie aussi les scripts, les workflows et l'absence de secret dans l'historique.
- Photos du téléphone : ce qui est écarté dans Immich l'est aussi du téléphone, si on le souhaite. Seulement quand Immich a
  exactement le même fichier dans sa corbeille ; annuler remet la photo des deux côtés.
- « Que trier ? » : un album, un été, une année, ou deux dates au choix. Le tri commence aussitôt ; un album terminé quitte la
  liste, avec un bravo s'il n'y avait rien à trier, jusqu'à ce qu'on y ajoute des photos.
- 21 trophées au lieu de 6, avec la progression de chacun ; les trois plus proches sont sur l'accueil.
- Ménage : nombre de photos regardées, et les photos déjà vérifiées ne le sont plus la fois suivante.
- Ménage, dans un menu à part : captures d'écran de plus d'un mois, tickets et factures de plus de deux ans, photos
  entièrement floues ou noires. Par pages de 12 ; on touche celles à garder, un OK envoie les autres à la corbeille.
- Personnes rares : jusqu'à deux photos de plus sont gardées pour quelqu'un que l'on a nommé dans Immich et qui figure sur
  30 photos ou moins. Jamais celles qui sont nettement ratées.
- « Dernières photos écartées », tout en bas de l'accueil : reprendre une photo sans ouvrir Immich.
- Le nombre de photos triées survit à une réinstallation : les photos gardées sont comptées grâce à l'étiquette.
- Connexion avec une clé d'API, pour qui préfère la créer. Les droits qui manquent sont nommés.
- Mise à la corbeille d'Immich : après chaque OK, les photos non gardées y
  vont, et peuvent être reprises. Refusé si la corbeille du serveur est désactivée. Ce qui n'a pas pu être envoyé repart seul.
- Annulation de plusieurs OK de suite ; les photos reviennent de la corbeille.
- Étiquette « Florilège » dans Immich sur les photos gardées : après une réinstallation ou sur un autre téléphone, elles
  ne sont plus proposées.
- Albums : une photo rangée dans un album est gardée ; sinon la photo gardée prend la place de celle qui part.
- « Attitudes différentes » : signale les séries où garder deux photos peut avoir du sens.
- Options : version installée et « Chercher une nouvelle version ». Recherche aussi au retour dans l'application, au plus
  toutes les 12 heures.
- Script `scripts/release/setup-signing.sh` : crée la clé de signature et la confie à GitHub.
- Connexion avec les identifiants Immich ; la clé d'API en lecture seule se crée toute seule.
- Moteur de tri local : copies, rafales, scènes distinctes, meilleure photo et raison.
- Détail du choix pour chaque photo, caché par défaut, avec une option pour l'afficher d'office.
- Version `dev` pour les testeurs, à côté de la version finale, avec des journaux sans donnée personnelle.
- Simulation : choix déjà faits, validés 10 séries à la fois par un seul OK ; corrections, résultats et partage
  sans photo.
- Photos en plein écran : glisser de l'une à l'autre, zoom commun pour comparer un détail.
- Accueil : nombre de photos et de vidéos, photos triées depuis le début, prochain palier.
- Annulation du dernier OK ; date des photos et années écoulées.
- Ordre au choix : les plus récentes puis les groupes les plus fournis, ou « Surprise ».
- Composition : horizon penché, sujet coupé et place du visage départagent les photos presque égales.
- Accueil : un souvenir, photo prise vers la même date une autre année.
- Mise à jour depuis les releases GitHub, en un toucher, avec vérification de la signature. Désactivable.
- « D'autres photos » : passe aux séries suivantes et cherche les photos ajoutées entre-temps.
- Comparaison : glisser passe d'une série à la suivante, aussi en plein écran après la dernière photo.
- « N'en garder aucune ».
- Accueil : date du jour, prochaines séries en images, photos triées sur 7 jours, photos en trop et leur poids, part des
  choix gardés tels quels, et état de la recherche. Les jours restent sur le téléphone, ils ne sont pas envoyés.
- Après chaque OK : un bravo avec la plus belle photo gardée et ce qui a été fait. Niveaux, trophées, jours de suite.
- « Garder ce choix » passe à la série suivante.
- Composition : équilibre de l'image, note d'ensemble toujours affichée, et ce qui a fait la différence.
- Détail du choix en fiche : note sur 100, barres en couleur pour la meilleure photo, défauts en mots simples.
- Réseau instable : nouveaux essais automatiques, et le tri continue avec les séries déjà prêtes.
- Résultats : envoyés en un seul petit fichier, avec les dernières mesures de l'application (temps, mémoire, erreurs).
- Résultats : un chiffre qui résume les autres.
- Plein écran : bouton « Zoomer », en plus du double appui et du pincement.
- Téléphone couché : les boutons passent à côté des photos. Sur tablette, les lignes ne traversent plus l'écran.
- Légère vibration quand une photo est gardée ou retirée du choix, et sur OK (suit le réglage d'Android).
- Une photo pas encore disponible le dit, et revient toute seule avec le réseau.

### Modifié
- L'adresse d'Immich est en `https`, sauf si `http://` est écrit devant : avant, une adresse de la maison finissait par être essayée en
  `http` sans le dire.
- CI en trois parties côte à côte, tests en parallèle, téléchargements gardés d'une fois sur l'autre.
- Textes revus : un mot par idée (garder, mettre à la corbeille, série, annuler), et plus de « je » dans ce que l'on touche.
- Changer « Quelles photos d'abord ? » garde les séries déjà corrigées.
- Sans Immich, la seconde autorisation n'est proposée qu'à la deuxième confirmation d'Android.
- L'interrupteur de la corbeille n'est plus sur la connexion ordinaire ; il est dans les options.
- Une erreur de connexion s'affiche sous le champ en cause. Les écrans tiennent avec le plus grand texte d'Android.
- Nouvelle icône, la fleur d'Immich dans un cadre bleu, pour ne plus confondre les deux applications.
- Confettis plus nombreux et plus lents, à vitesse régulière.
- Grandes photothèques (100 000 photos et plus) : moins de mémoire pendant l'analyse, fichiers qui ne grossissent plus avec
  les années de tri, et recherche des photos ratées environ 20 fois plus rapide.
- Application cinq fois plus légère : les modèles des visages tournent sans bibliothèque native. Tous les téléphones, pas
  seulement arm64.
- Batterie : plus aucun calcul ni téléchargement quand l'application n'est pas à l'écran ou que deux séries d'avance
  sont prêtes ; visages lus seulement dans les séries ; moins d'écritures.
- Bouton retour en haut de chaque écran ; flèches plus discrètes que le bouton principal ; anneau qui se remplit.
- Nouvelle icône : la fleur d'Immich et une coche, avec une version sombre et une pour les icônes à thème.
- Textes à une taille normale, qui suit celle réglée dans Android ; vrais boutons avec icône à la place des textes à
  toucher ; résultats alignés.
- Recherche plus rapide : plusieurs groupes à la fois, et les très gros groupes ne bloquent plus les autres.
- Les séries déjà trouvées sont gardées (sans nom ni lieu) : elles s'affichent dès la réouverture.
- Habillage « Formes » : grands blocs arrondis, anneau de progression, photos plus grandes, bouton toujours en place.
- Couleurs du téléphone (Material You), en clair et en sombre.
- Démarrage : les premières photos sont proposées sans attendre la liste complète. Aperçus chargés d'avance.

### Corrigé
- Album : si Immich ne répond pas bien au moment d'y mettre la photo gardée, l'autre reste en place et l'envoi est refait. Elle
  partait quand même, et l'album perdait ce moment.
- Une adresse de la maison saisie avec `https://` n'est plus essayée en `http`, où le mot de passe passerait en clair.
- « Changer de compte » dit que l'accès du téléphone reste ouvert dans Immich, où l'on peut le supprimer.
- La clé de signature est réservée aux workflows de `main` (environnement `release` de GitHub).
- Le bravo ne part plus seul : un appui tardif pouvait valider 10 séries jamais vues. L'OK attend aussi une seconde.
- Dans une série ouverte, la flèche en haut à gauche revient à la liste. « Série 2 sur 10 » est au-dessus de « Garder ce choix ».
- Clé refusée par Immich : l'adresse et le tri sont gardés, et le message le dit. Un autre compte ne reprend plus le tri du premier.
- Une panne de corbeille s'affiche en premier sur l'accueil, avec quoi faire.
- « Changer de compte » dit ce qui est effacé, et combien de choix ne sont pas encore envoyés.
- Ménage : les tickets de travaux et de gros achats sont à garder, le texte ne dit plus que la garantie est passée.
- « Résultats » est dans les options, et ne parle plus d'essai.
- La lecture de la photothèque s'arrête aussitôt quand on change de sélection, au lieu d'aller jusqu'au bout.
- Photothèque déjà triée avec une autre installation : la première série se faisait attendre des minutes. Les groupes prometteurs
  passent d'abord, et les paires impossibles ne sont plus téléchargées.
- Photos d'un même moment éparpillées dans plusieurs séries : regroupement plus souple, surtout entre mêmes personnes.
- « OK » sans effet juste après le retour d'une série ; chaque appui a maintenant une réponse visible.
- La mention « Gardée » ne cache plus le bas de la photo.
- Mémoire : trois photos décodées au plus à la fois ; un manque de mémoire laisse le groupe pour plus tard au lieu de
  risquer de fermer l'application.
- Très grandes photothèques : recherche des copies environ cinq fois plus rapide, et liste complète relue au plus toutes
  les 12 heures tant qu'il reste deux séries prêtes.
- Une photo ou une réponse inattendue du serveur n'arrête plus l'application : elle est laissée de côté.
- Un coffre-fort Android qui ne répond pas ramène à la connexion au lieu de fermer l'application.
- Zoom : la photo voisine, agrandie elle aussi, ne recouvre plus celle que l'on regarde.
- Un double appui sur OK ne valide plus la série suivante sans l'avoir vue.
- Les changements d'une série en cours survivent à la fermeture de l'application.
- Un fichier de réponses abîmé est mis de côté au lieu d'être écrasé.
- Une photo dont la date est illisible n'arrête plus toute l'analyse.
- Lecteur d'écran : chaque série et chaque bouton « Agrandir » a son numéro ; textes pâles corrigés.
- Un changement n'est plus perdu en revenant en arrière.
- Une version réduite n'est plus préférée à son original, et ne coupe plus une série en deux.
- Deux captures d'écran différentes (un tableau et sa suite) ne sont plus comparées.
- Deux dessins ou deux pages différents, photographiés au même endroit, ne sont plus pris pour la même photo.
- Les photos partagées par un partenaire Immich ne sont plus proposées. Une reconnexion est demandée une fois.
