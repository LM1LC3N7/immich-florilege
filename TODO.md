# À faire

Ce qui est fait est dans [CHANGELOG.md](CHANGELOG.md), les décisions dans [docs/reprise.md](docs/reprise.md).

## Avant de donner l'application aux proches

Sur de vraies photos de famille :

- [ ] Vérifier le regroupement (ligne `apart` du journal)
- [ ] Pages de documents : vérifier qu'aucune ne passe, et qu'aucune vraie série n'est écartée
- [ ] Vérifier la détection des yeux fermés
- [ ] Répondre à environ 200 séries, puis régler les poids. Cible : aucune photo voulue perdue dans 99 % des `SURE` et 90 % des
      `LIKELY`

Sur un vrai téléphone :

- [ ] Essayer avec TalkBack et le texte au plus grand
- [ ] Lecture unique des pixels : confirmer le gain sur le Pixel (moitié moins de temps sur un serveur)
- [ ] Lire une vidéo depuis « Vidéos », en Wi-Fi et en 4G ; finir un mois ; relever un défi
- [ ] Refaire l'essai avec une personne qui découvre, avec les cartes à glisser et l'adresse d'abord
- [x] Chiffres gardés dans Immich : réinstaller l'application et les retrouver
- [x] En famille : essayer à deux comptes, dont un que l'application ajoute seule à l'album (0.7.1)
- [ ] En famille : se retirer, et vérifier que l'application n'y revient pas à l'ouverture suivante
- [ ] Photos du téléphone : essayer la corbeille, et vérifier que l'app Immich ne renvoie pas une photo retirée

## Avant de l'annoncer à la communauté

- [ ] Sans Immich : essayer sur un vrai téléphone, d'abord sur un petit lot
- [ ] Essayer la première recherche écran éteint, sur un vrai téléphone (Android 17)
- [ ] Pendant la charge, une nuit sur un vrai téléphone : départ, température, durée, suite après une coupure d'Android
- [ ] Vérifier sur une grande photothèque déjà triée que la première série vient vite (`isLikely`)
- [ ] Parcours complet de la version minifiée sur un émulateur, puis avant chaque release ([docs/tests.md](docs/tests.md))
- [ ] Nom du dépôt (`immich-...`) : prévenir l'équipe d'Immich
- [ ] Liste des licences dans l'application

## Version web : iPhone, ordinateur, Android ([docs/web.md](docs/web.md))

- [x] Prototype en lecture seule, avec les écrans d'Android
- [x] Essai sur un ordinateur
- [ ] L'essayer sur Android avec le JIT, et sur un vrai iPhone (iOS 18.2 ou plus), avec `?times`
- [x] Même dépôt et mêmes fichiers que l'application, construite par la CI
- [x] Page pour GitHub Pages, où l'on écrit l'adresse d'Immich
- [ ] Activer GitHub Pages (Settings > Pages), lancer « Web page », autoriser la page dans le proxy d'Immich
- [x] Corbeille, étiquette et reprise d'une photo, avec le code d'Android ; image de conteneur
- [x] Une réponse perdue juste après la mise à la corbeille (Android aussi) : la photo est comptée et montrée dans « Corbeille »
- [ ] Ensuite seulement : ménage, SSO d'Immich, test automatique des écrans

## Plus tard

- [x] Proposer aussi la copie ancienne d'une photo vue au démarrage (photos en double, mêlées aux séries)
- [x] Composition : place devant le regard. La recherche d'Immich par le sens, mesurée, ne sait pas choisir entre deux photos ([docs/moteur.md](docs/moteur.md))
- [ ] Photos en double : sur le téléphone seul aussi ; mesurer sur une grande photothèque la durée de la recherche
- [ ] Lien ou QR code de préparation : la personne ne saisit que son mot de passe
- [x] Analyse la nuit, en charge et en Wi-Fi
- [ ] Pendant la charge : comparer aussi les photos ratées du ménage, longues à chercher
- [ ] Autorités de certification privées
- [ ] Ménage : mesurer sur de vraies photos la part de celles que la personne garde ; flou de bougé et flou partiel
- [ ] Photos pense-bête, parkings et images reçues par message : mesurer sur une vraie photothèque de famille la part de celles que la
      personne garde
- [ ] Personnes rares : mesurer le seuil de 30 photos, choisi à la main ; seules comptent les personnes nommées
- [ ] Garder deux photos d'office quand elles racontent deux choses : à mesurer. Sur 96 séries, 12 ont deux photos gardées ;
      les « attitudes différentes » couvrent les 4 séries de personnes concernées, parmi 16 signalées. Trop peu pour décider
- [x] Vidéos en double, très courtes, reçues, les plus lourdes ; mois par mois ([docs/recherche.md](docs/recherche.md))
- [x] Vidéos : comparer des images des vidéos, après de fausses copies vues sur une vraie photothèque ; vidéos très proches
- [ ] Vidéos : mesurer sur une vraie photothèque la part de fausses copies et de celles que la personne garde ; lecture d'une vidéo 4K
- [ ] Vidéos dans la poche (noires, sans rien) : il faudrait lire la vidéo
- [ ] Vidéos du téléphone sans Immich
- [ ] Version web : vidéos et mois par mois
- [ ] Photo du mois
- [ ] Une fois le tri fini, un souvenir partagé : l'album des plus belles photos de l'année
