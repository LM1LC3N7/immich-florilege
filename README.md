# Florilège

Application Android pour trier sans effort les photos d'un serveur [Immich](https://immich.app) 4, ou celles du téléphone :
elle repère les photos qui se ressemblent, propose la meilleure, et la personne n'a qu'à valider.

Les photos restent sur le téléphone et, s'il y en a un, sur votre serveur Immich. Pas de cloud, pas de service
Google, pas de LLM, pas de statistiques d'usage.

> **L'application ne supprime rien pour de bon.** Les photos non gardées vont à la corbeille d'Immich, d'où elles se reprennent.
> Pour seulement essayer, couper « Mettre à la corbeille » à la connexion : l'application compare alors ses choix aux vôtres,
> avec une clé Immich en lecture seule.

La suite est dans [TODO.md](TODO.md), les maquettes dans [docs/maquettes](docs/maquettes/README.md).

## Utilisation

1. Installer l'APK de la [dernière version](https://github.com/LM1LC3N7/immich-florilege/releases/latest), puis dire où sont les photos : dans Immich (adresse du serveur, e-mail et mot de passe) ou
   [seulement sur le téléphone](#sans-immich).
2. L'accueil affiche le nombre de vos photos et vidéos, et tout ce qui a été trié depuis le début.
   Les photos partagées par un partenaire Immich ne sont ni comptées ni proposées. Un souvenir s'y ajoute : une
   photo prise vers la même date une autre année.
3. L'application montre 10 séries avec un choix déjà fait. « OK pour ces 10 séries » valide tout, et « Annuler le
   dernier OK » reprend les derniers, un par un. Après chaque OK, le bravo
   attend « Continuer ». « Voir d'autres séries » en montre 10 autres ; les premières reviendront à la fin. Les pages d'un
   document ne sont jamais proposées : elles se ressemblent, mais chacune compte.
4. Pour changer une série, la toucher ; glisser passe à la série suivante. On peut n'en garder aucune. Chaque
   changement compte tout de suite, même en revenant en arrière. « Agrandir » montre les photos en plein écran : glisser de l'une à l'autre,
   pincer ou toucher deux fois pour zoomer. Les flèches gardent le zoom, pour comparer le même détail.
5. Options > « Résultats » montre ce que vous avez corrigé ; ces chiffres deviennent fiables vers 200 réponses. « Envoyer les
   résultats » partage les choix et les mesures, jamais les photos.

Options > « Quelles photos d'abord ? » :

- **Les plus récentes** (par défaut) : les trois derniers mois, puis les groupes qui ont le plus de semblables ;
- **Surprise** : des souvenirs de toutes les années, dans un ordre différent à chaque fois.

### La corbeille

Active par défaut ; l'interrupteur est dans les options (et à la connexion par clé d'API). L'activer plus tard demande de se
reconnecter une fois, car il faut une clé qui peut mettre à la corbeille et étiqueter.

- Après chaque OK, les photos non gardées vont à la corbeille d'Immich. « Annuler le dernier OK » les en ressort, plusieurs OK de
  suite si besoin ; ensuite, elles se reprennent dans Immich (Corbeille), 30 jours avec ses réglages d'origine.
- Rien ne part si la corbeille d'Immich est désactivée, si la photo est à un partenaire, favorite, notée ou retouchée, ni si la
  photo à garder a disparu entre-temps.
- Les photos gardées reçoivent l'étiquette **« Florilège »** dans Immich. L'application réinstallée, ou installée sur un
  autre téléphone, ne les propose plus. Le fichier de la photo ne change pas : Immich range l'étiquette à côté (`.xmp`).
  Cela vaut aussi pour ce que l'on garde dans le « Ménage » : captures d'écran, tickets, photos ratées.
  Supprimer cette étiquette dans Immich fait tout recommencer. Celle des versions d'essai, « Tri photos », compte toujours.
- Si la photo retirée était dans un album, la photo gardée y prend sa place.
- Les réponses données pendant l'essai ne sont appliquées que si on le demande, au même endroit.

Immich n'a pas de droit limité à la corbeille : cette clé permettrait aussi de supprimer pour de bon. L'application ne le
demande jamais (`Trash.kt`, vérifié par les tests).

### Mettre aussi les photos du téléphone à la corbeille

Une fois la corbeille active, l'accueil propose de faire la même chose sur le téléphone. L'application n'y cherche que les
photos mises à la corbeille d'Immich, et n'y touche que si Immich a **le même fichier, à l'octet près, dans sa corbeille**. Une photo
qui n'est que sur le téléphone n'est donc jamais retirée. Elle reste 30 jours dans la corbeille du téléphone, et « Annuler le
dernier OK » la remet des deux côtés.

Android demande deux accords : voir les photos (« Tout autoriser »), puis les gérer. Sans le second, il fait confirmer après
chaque OK. Sans Immich, ce second accord n'est proposé qu'à la deuxième confirmation.

### Sans Immich

« Seulement sur ce téléphone », au premier écran : pas de compte, pas de serveur. L'application trie les photos du téléphone et
met les autres à sa corbeille.

- **Il n'y a pas d'autre copie.** Android vide sa corbeille après 30 jours : les photos sont alors perdues.
- « Que trier ? » propose les dossiers du téléphone à la place des albums.
- Ce qui manque, car c'est Immich qui le calcule : yeux fermés et sourires, personnes rares, tickets et factures, et les photos
  presque identiques prises à des dates éloignées. Les copies exactes sont trouvées. Un message prévient pour les visages
  avant de commencer.
- **Passer à Immich plus tard** : Options > « Passer à Immich », une fois les photos copiées sur le serveur. Celles déjà triées y
  sont reconnues par leur contenu et ne sont pas proposées à nouveau. L'accueil propose alors de mettre à la corbeille d'Immich
  celles qu'on n'avait pas gardées.

### Trier un album ou une période

Accueil > « Que trier ? » : toute la photothèque, un été, une année, deux dates au choix, ou un album d'Immich (avec
une recherche au-delà de 15). Seules les photos
de la sélection sont comparées entre elles, et le tri commence aussitôt. Quand il n'y a plus rien à y trier, l'application le
dit et revient à toute la photothèque. Un album terminé quitte la liste ; il y revient quand on y ajoute des photos dans Immich.

### Faire le ménage

Accueil > « Ménage » : captures d'écran (plus d'un mois), tickets et factures (plus de deux ans), photos entièrement floues ou
noires. L'application en montre 12 à la fois. On touche celles à garder, et un OK envoie les autres à la corbeille. Une photo
favorite, notée, retouchée, rangée dans un album ou avec une personne reconnue par Immich n'est jamais proposée. Les tickets
demandent la lecture de texte d'Immich (OCR).

### Les petits visiteurs

De temps en temps, un papillon, une coccinelle, un escargot, un chat, un hérisson ou une famille de canards traverse l'accueil,
l'écran de bravo ou l'attente. Ils posent aussi pour l'écran de préparation, où l'on voit une petite photo choisie parmi trois. On peut les toucher, et le « Carnet des visiteurs » de l'accueil garde ceux qu'on a vus. Jamais
pendant le choix des photos, ni si les animations d'Android sont coupées. Options > « De petits visiteurs surprises ».

### Se raviser

« Annuler le dernier OK », sur le bravo, au-dessus des séries, et en haut de la « Corbeille ». De plus,
le bouton « Corbeille » de l'accueil montre les 30 dernières photos mises à la corbeille : on en touche une pour l'agrandir,
puis « Reprendre cette photo ».

### Se connecter avec une clé d'API

Pour les utilisateurs avancés : « Utiliser une clé d'API », sur l'écran de connexion. L'écran donne la liste des droits à cocher
dans Immich, et dit lesquels manquent. L'application ne modifie ni ne supprime jamais cette clé.

### Autres options

On peut aussi y choisir de valider 5 ou 20 séries d'un coup.

La clé d'API est créée toute seule. Le mot de passe sert une fois et n'est pas conservé. La clé est
visible dans Immich (Paramètres du compte > Clés d'API) sous le nom « Florilège - … » ; l'y supprimer
coupe l'accès de l'application. « Changer de compte » l'efface du téléphone, pas d'Immich.

**Il faut** Android 12 ou plus récent et, pour trier un serveur, Immich 4 avec la connexion par
mot de passe. Hors de la maison, l'adresse doit être en `https` : l'application refuse d'envoyer un mot
de passe en clair sur Internet. Sans rien devant l'adresse, c'est toujours `https`, à la maison aussi ; pour un Immich de la maison
sans certificat, écrire `http://` devant (`http://immich.lan`, `http://192.168.1.20`). Le port 2283 est alors essayé ensuite.

## Comment les photos sont choisies

Voir [docs/moteur.md](docs/moteur.md). Les seuils actuels sont des valeurs de départ : la simulation
sert justement à les régler.

### Comprendre un choix

Dans une série ouverte, « Voir le choix de l'application » affiche pour chaque photo le verdict et les points de
chaque critère. Pour l'avoir d'office : Options > « Toujours afficher pourquoi une photo est gardée ».

Pour comprendre la méthode dans l'application : accueil ou options > « Comment l'application choisit ».

## Vie privée et sécurité

- Aucun SDK Google qui parle à Google : ni Play Services, ni Firebase, ni ML Kit, ni MediaPipe. L'interface
  utilise AndroidX et Compose, des bibliothèques libres de Google qui fonctionnent sans réseau.
- Chaque autorisation est expliquée sur un écran avant la question d'Android : pourquoi, ce que l'application ne fait jamais, et
  ce qui marche encore si l'on refuse.

  | Autorisation | Demandée |
  |---|---|
  | Voir les photos et leur lieu | Sans Immich, ou pour la corbeille du téléphone |
  | Gérer les photos sans confirmer | Dans les mêmes cas ; facultative |
  | Réseau local (Android 17) | Quand l'adresse d'Immich est à la maison |
  | Installer des applications | Pour ses propres mises à jour |
  | Notifications | Si l'on touche « Prévenir quand c'est prêt », pendant la toute première préparation ; facultative |

  Internet sert à joindre Immich et à chercher les mises à jour ; Android ne demande rien pour cela, ni pour continuer la
  première préparation quand on quitte l'application (service au premier plan et maintien en éveil, une heure au plus).
  `scripts/ci/check-privacy.sh` bloque la CI si une
  mise à jour en ajoute une autre ou embarque du code de suivi connu.
- À l'ouverture, la version finale demande à GitHub s'il existe une version plus récente, sans rien envoyer d'autre
  que ce qu'un site reçoit toujours (adresse IP). Cela se coupe dans les options. Une mise à jour n'est installée que
  si sa signature est celle de l'application : voir [docs/release.md](docs/release.md). Pour chercher tout de suite :
  Options > « Chercher une nouvelle version ».
- Les photos du téléphone sont comparées sur place : rien n'est envoyé.
- La clé Immich est chiffrée par le Keystore du téléphone. Aucune photo n'est écrite sur le téléphone.

## Version de test

`./gradlew assembleDev` produit `app/build/outputs/apk/dev/app-dev.apk`. Elle s'installe à côté de la version
finale (`co.milcent.florilege.dev`). Sa clé de signature est publique (`app/dev.jks`) : elle ne sert qu'aux tests.

En cas de problème sur GrapheneOS : appui long sur l'icône > Infos sur l'appli > Afficher les journaux. Les
lignes `Florilege` donnent le type d'erreur, sans adresse, nom ni photo. Les autres lignes viennent d'Android :
à relire avant de les partager.

## Développement

```bash
./gradlew spotlessApply                # met en forme (ktlint)
./gradlew test verifyRoborazziDebug    # tests du moteur, des écrans et de leur aspect, sans téléphone
./gradlew lintRelease assembleRelease  # Android Lint et APK (non signé)
```

Reprendre le projet : [docs/reprise.md](docs/reprise.md). Stratégie de test : [docs/tests.md](docs/tests.md). Choix d'ergonomie : [docs/ergonomie.md](docs/ergonomie.md).

Tests sur un vrai Immich (de test) : créer un compte, le remplir avec
`scripts/dev/fake-library.py URL EMAIL MOT_DE_PASSE`, attendre la fin de l'analyse d'Immich, puis lancer
`./gradlew :immich:test` avec `IMMICH_TEST_URL`, `IMMICH_TEST_EMAIL` et `IMMICH_TEST_PASSWORD`.

## Licence

GPL-3.0, voir [LICENSE](LICENSE) et [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Projet indépendant,
sans lien avec l'équipe d'Immich.
