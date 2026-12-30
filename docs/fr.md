[English](../README.md) · **Français**

<img src="logo/florilege.svg" width="96" alt="">

# Florilège

Une application Android pour trier sans effort les photos d'un serveur [Immich](https://immich.app). Elle repère les photos qui se
ressemblent, choisit la meilleure de chaque série, et vous validez d'un seul bouton. Les autres vont à la corbeille.

<p>
  <img src="captures/home-fr.webp" width="24%" alt="Accueil : 640 photos triées, 3 séries prêtes, et le mois de juin au fil des ans">
  <img src="captures/series-fr.webp" width="24%" alt="Le choix proposé : une photo gardée par série">
  <img src="captures/viewer-fr.webp" width="24%" alt="Plein écran : un seul bouton pour garder la photo ou la mettre à la corbeille">
  <img src="captures/scene-fr.webp" width="24%" alt="Que gardez-vous : les photos côte à côte et leurs notes">
</p>

- **Quelles photos ?** Les vôtres seulement, sur votre propre serveur Immich. Celles qu'un partenaire partage ne sont ni comptées ni
  proposées.
- **Où vont-elles ?** Nulle part : elles sont comparées sur le téléphone, par des mesures et de petits modèles de visage, sans aucun
  LLM. Pas d'autre compte que celui d'Immich, pas de cloud, pas de service Google, pas de statistiques d'usage.
- **Peut-on revenir en arrière ?** Oui, tant que la corbeille n'est pas vidée. Immich la garde 30 jours par défaut, **puis les photos
  sont supprimées**.
- **Qu'est-ce qui n'est jamais proposé ?** Les photos favorites, notées, retouchées ou avec une légende, les piles, et les pages
  d'un document.

> **Faites d'abord une sauvegarde**, comme avant tout outil qui modifie une photothèque. La corbeille est **active dès le départ**. Pour
> seulement essayer, connectez-vous, puis coupez Options > « Mettre à la corbeille d'Immich les photos non gardées » **avant le
> premier OK** : vos photos dans Immich restent telles quelles.

Florilège est un projet indépendant, **sans lien avec Immich** ni approbation de son équipe. Il est jeune : essayé sur peu de téléphones
et de photothèques.

## Installer

Il faut **Android 12** ou plus récent, et **Immich 4** ou plus récent avec un mot de passe, un SSO (OAuth) ou une clé d'API.

1. Sur le téléphone, ouvrir la [dernière version](https://github.com/LM1LC3N7/immich-florilege/releases/latest) et télécharger le fichier
   qui finit par `.apk`.
2. L'ouvrir. Android demande d'autoriser le navigateur à installer des applications : accepter, puis revenir et installer.
3. Ouvrir Florilège, écrire l'adresse de votre Immich, puis se connecter. L'application ne montre que ce que votre Immich accepte :
   e-mail et mot de passe, ou votre page de connexion habituelle (SSO). Une clé d'API fonctionne aussi.

L'adresse est en `https`, sauf si vous écrivez `http://` devant, ce qui n'est accepté qu'à la maison (`http://192.168.1.20`) : un mot de
passe ne passe jamais en clair sur Internet. Le port 2283 est essayé aussi.

**Avec [Obtainium](https://github.com/ImranR98/Obtainium)**, si vous l'utilisez déjà pour suivre vos applications, toucher sur le
téléphone :

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/LM1LC3N7/immich-florilege"><img src="obtainium.png" height="48" alt="Installer avec Obtainium"></a>

Le lien passe par le site d'Obtainium, qui affiche des publicités et compte les visites. Pour l'éviter, coller
`https://github.com/LM1LC3N7/immich-florilege` dans Obtainium > « Ajouter une application ». Couper ensuite la recherche automatique dans
Florilège : une seule suffit.

**SSO.** Votre page de connexion habituelle s'ouvre dans le navigateur : l'application ne voit jamais le mot de passe, et les clés d'accès
(passkeys) fonctionnent. Si l'application Immich se connecte déjà ainsi, il n'y a rien à régler : l'adresse de retour est la même,
`app.immich:///oauth-callback`. Le navigateur doit connaître « Auth Tab » (Chrome 137 ou plus récent, et ceux qui en dérivent) ; sinon,
utiliser une clé d'API. Fermer un compte dans le SSO ne supprime pas la clé de l'application : la supprimer aussi dans Immich.

**Mises à jour.** À l'ouverture, l'application cherche une nouvelle version sur GitHub et propose « Mettre à jour ». Pour chercher tout de
suite : Options > « Chercher une nouvelle version ». Android demande une autorisation la première fois. La recherche automatique se coupe
dans les options.

## Utiliser

L'application montre 10 séries avec un choix déjà fait. « OK pour ces 10 séries » valide tout ; « Annuler le dernier OK » reprend les
derniers, un par un. Pour changer une série, la toucher. On peut garder plusieurs photos, ou aucune.

Une photo trouvée en double arrive parmi ces séries : « La même photo, en plusieurs versions », même si l'une d'elles est triée depuis
longtemps. La meilleure qualité reste, et prend la place de l'autre dans ses albums.

- **Que trier ?** Tout, une année, un été, deux dates, ou un album.
- **« Juin, au fil des ans »** : sur l'accueil, trois photos du mois, d'années différentes. En toucher une l'agrandit. « Voir dans
  Immich » l'ouvre dans l'application Immich ou, sans elle, sur votre serveur dans le navigateur. « Ne plus montrer cette photo » écarte un
  souvenir pénible : rien ne change dans Immich.
- **Ménage** : vieilles captures d'écran, tickets, photos entièrement floues ou noires, images reçues par message avec un peu de texte
  (blagues, vœux). On touche celles à garder. Si la recherche intelligente et la lecture du texte d'Immich sont allumées, aussi les photos
  pense-bête : étiquettes, écrans, parkings, tableaux.
- **Vidéos** : les copies faites par une messagerie (la meilleure reste), les très proches, les très courtes, les vieux enregistrements
  d'écran, celles reçues par message, et les plus lourdes, là où se trouve le plus de place. Le triangle lance la vidéo avant de décider.
  Les copies sont montrées avec celle qui reste : durée, dimensions, poids et albums de chacune.
- **Mois par mois** : toutes les photos d'un mois, page par page. Tout reste, sauf ce que l'on touche.
- **Le défi du jour** : une petite chose à faire, différente chaque jour. Rien n'est perdu si on la saute.
- **Vos chiffres** (photos triées, place gagnée, trophées) reviennent tout seuls si l'application est réinstallée, ou si vous triez sur
  un deuxième téléphone avec le même compte.
- **En famille** : les chiffres des autres sont sur l'accueil ; touchez le grand chiffre pour voir tous les scores et vos trophées.
  L'application rejoint seule un album Immich partagé où quelqu'un montre déjà un score, ou dont le nom contient « Florilège ». Elle le
  dit, et « Retirer mes chiffres » les enlève : elle n'y revient pas. Pour tout autre album partagé, c'est vous qui le choisissez.
- **Corbeille** : les 30 dernières photos retirées, à reprendre une par une. Les plus anciennes sont dans la corbeille d'Immich.
- **Comment l'application choisit** : ce qui compte, et combien. Dans une série ouverte, « Voir le choix de l'application » donne les
  points de chaque photo.
- Options > **Résultats** : ce que vous avez corrigé. « Envoyer les résultats » partage les choix et des chiffres, jamais les photos.

## Ce qui change dans Immich

Avec la corbeille active, après chaque OK :

- les photos non gardées vont à la corbeille d'Immich. Rien ne part si cette corbeille est désactivée dans Immich, ou si la photo à garder
  a disparu ;
- les photos gardées reçoivent l'étiquette **« Florilège »** : elles ne sont plus proposées, même après une nouvelle installation.
  Supprimer cette étiquette fait tout recommencer. Le fichier de la photo ne change pas ;
- la photo gardée prend la place de la photo retirée dans ses albums. Si un album ne l'accepte pas, les deux restent ;
- **vos chiffres**, seulement des totaux, sont écrits dans les *métadonnées* des trois plus anciennes photos triées : Immich n'a pas
  d'endroit pour les données d'une application, et ne montre celles-ci nulle part. Une personne qui voit une de ces photos dans un album
  partagé pourrait les lire avec un outil.

**En famille**, un commentaire par personne dans l'album partagé, que tous ceux qui voient l'album peuvent lire :
`🌸 Florilège · 📷 312 · 💾 1.2 GB · 🔥 40` (photos triées, place gagnée, photos des 7 derniers jours). Rien d'autre n'y est écrit.

**Bibliothèques externes.** Quand sa corbeille se vide, Immich supprime aussi le fichier d'origine d'une bibliothèque externe, sauf si le
dossier est [monté en lecture seule](https://docs.immich.app/features/libraries) (`:ro`).

**Accès.** Le mot de passe sert une fois et n'est jamais conservé. L'application crée sa propre clé d'API, visible dans Immich sous le nom
« Florilège - … » ; l'y supprimer coupe l'accès. Immich n'a pas de droit limité à la corbeille : cette clé permettrait aussi de supprimer
pour de bon. L'application ne le demande jamais (`Trash.kt`, vérifié par les tests). Elle a aussi le droit de modifier les détails d'une
photo, le plus étroit qu'Immich propose pour garder vos chiffres, et ne s'en sert pour rien d'autre (`FigureNotes.kt`). Pour une clé sans ce droit, choisir « Utiliser une clé
d'API » à la connexion et y couper la corbeille.

**Copies sur le téléphone.** L'application peut aussi les mettre à la corbeille d'Android, seulement si Immich a le même fichier, à l'octet
près, dans la sienne.

## Sans Immich (expérimental)

« Je n'ai pas de serveur Immich », sous l'adresse, trie les photos du téléphone, sans serveur. **C'est peut-être leur seule copie** : Android vide sa corbeille
après 30 jours, et les photos sont alors perdues. Ce mode n'a été essayé que sur émulateur. Faites une sauvegarde et commencez par un petit
dossier. Les visages, les yeux fermés et les tickets n'y sont pas reconnus. On peut passer à Immich plus tard sans refaire le tri.

## Vie privée et sécurité

- Ni Play Services, ni Firebase, ni ML Kit, ni bibliothèque de suivi. La CI vérifie chaque APK (`scripts/ci/check-privacy.sh`).
- La recherche de mise à jour ne dit à GitHub que ce qu'un site reçoit toujours (adresse IP).
- La clé Immich est chiffrée par le téléphone. Aucune photo n'y est écrite.
- Chaque autorisation est expliquée sur un écran avant la question d'Android :

| Autorisation | Quand |
|---|---|
| Voir les photos et leur lieu | Sans Immich, ou pour les copies sur le téléphone |
| Gérer les photos sans confirmer | Mêmes cas ; facultative |
| Réseau local (Android 17) | Quand Immich est à la maison |
| Installer des applications | Pour ses propres mises à jour |
| Notifications | Pour montrer le travail fait pendant la charge, et dire quand les premières séries sont prêtes ; facultative |

**Vérifier un APK.** `apksigner`, des outils de compilation d'Android, doit afficher ce SHA-256 pour le certificat :

```bash
apksigner verify --print-certs florilege-X.Y.Z.apk
# 97eb8bd5aa157455f20acb2b36b5e33da6324381d6182d8fc177464a6d948fe6
```

Signaler une faille en privé : voir [SECURITY.md](../SECURITY.md). Pour le reste, ouvrir un
[ticket](https://github.com/LM1LC3N7/immich-florilege/issues), en français ou en anglais.

## Fait avec une IA, et des garde-fous

**Le code de Florilège est écrit par une IA** (Claude Code, d'Anthropic), depuis la première ligne. Je préfère le dire clairement : voici
comment le projet est mené, pour que chacun puisse en juger.

**Ce que je fais, comme responsable.** Je décide de ce que fait l'application et de ce qu'elle ne doit jamais faire. J'essaie les versions
sur mon téléphone et mes photos, et je renvoie ce qui ne va pas. L'IA fusionne et publie avec mon accord général, une fois tous les contrôles
passés. Une nouvelle fonction risquée sort d'abord comme pré-version, qu'aucun téléphone ne reçoit.

**Ce que fait l'IA.** Elle écrit le code, les tests et les documents, et dit ce qu'elle n'a pas pu vérifier. Elle n'a jamais la clé qui
signe l'application, ni accès à mon Immich : elle ne voit que ce que je choisis de lui envoyer.

**Ce qui limite les erreurs**

| Risque | Garde-fou |
|---|---|
| Perdre une photo | Toujours la corbeille, jamais de suppression directe. Chaque photo est revérifiée juste avant, et les tests coupent le travail à chaque étape |
| Un bug | Plus de 400 tests automatiques, un test qui échoue sans la correction pour chaque bug corrigé, les avertissements traités comme des erreurs, et des essais sur un vrai serveur Immich prévu pour cela |
| Une dépendance de trop, ou piégée | Seulement les briques habituelles d'Android (AndroidX, de Google) et de Kotlin (JetBrains) ; chaque fichier téléchargé est comparé à une empreinte connue, et une nouvelle version attend 7 jours |
| Une fuite | Ni suivi, ni service Google, vérifié dans chaque APK. Le code et son historique sont fouillés à la recherche de secrets oubliés |
| Une fausse mise à jour | L'application n'installe qu'un APK signé avec la même clé, et les versions publiées ne sont plus modifiables |
| Un oubli | [Règles écrites](../CLAUDE.md), [décisions et leurs raisons](reprise.md), et [ce qui n'est pas fait ou pas encore essayé](../TODO.md), tous publics |

**Ce que cela ne garantit pas.** Une IA se trompe parfois, et des tests aussi. Aucun expert extérieur n'a relu ce code. C'est pour cela que
la corbeille permet de revenir en arrière, et qu'une sauvegarde passe avant tout.

**Dans l'application, il n'y a pas d'IA générative** : des mesures et deux petits modèles de visage, qui tournent sur le téléphone. Vos
photos ne sont jamais envoyées à un service d'IA.

## Sur un iPhone ou un ordinateur (essai)

Une page web montre les mêmes écrans, faits avec les mêmes fichiers. Installée à côté de votre Immich, elle met à la
corbeille comme l'application. Sur GitHub Pages, où l'on écrit l'adresse de son Immich, elle montre seulement ce qui serait gardé. **Elle n'a
pas été essayée sur un vrai iPhone.** Comment l'installer, et ce qu'il faut savoir avant : [docs/web.md](web.md).

## Développer

Commandes, documents et licence : voir le [README](../README.md#development).
