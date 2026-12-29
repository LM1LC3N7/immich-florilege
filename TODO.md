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
- [ ] Refaire l'essai avec une personne qui découvre, avec les cartes à glisser et l'adresse d'abord
- [ ] Photos du téléphone : essayer la corbeille, et vérifier que l'app Immich ne renvoie pas une photo retirée

## Avant de l'annoncer à la communauté

- [ ] Sans Immich : essayer sur un vrai téléphone, d'abord sur un petit lot
- [ ] Essayer la première recherche écran éteint, sur un vrai téléphone (Android 17)
- [ ] Vérifier sur une grande photothèque déjà triée que la première série vient vite (`isLikely`)
- [ ] Parcours complet de la version minifiée sur un émulateur, puis avant chaque release ([docs/tests.md](docs/tests.md))
- [ ] Photos animées dont le clip serait perdu : le montrer et marquer la série « À vérifier »
- [ ] Nom du dépôt (`immich-...`) : prévenir l'équipe d'Immich
- [ ] Liste des licences dans l'application
- [ ] Une phrase sur l'usage de l'IA

## Version web : iPhone, ordinateur, Android ([docs/web.md](docs/web.md))

- [x] Prototype en lecture seule, avec les écrans d'Android
- [x] Essai sur un ordinateur
- [ ] L'essayer sur Android avec le JIT, et sur un vrai iPhone (iOS 18.2 ou plus), avec `?times`
- [x] Corbeille, étiquette et reprise d'une photo, avec le code d'Android ; image de conteneur
- [ ] Une réponse perdue juste après la mise à la corbeille (Android aussi) : la photo y est, mais n'est pas comptée ni montrée dans « Corbeille »
- [ ] Ensuite seulement : ménage, SSO d'Immich, construction dans la CI, test automatique des écrans

## Plus tard

- [ ] Proposer aussi la copie ancienne d'une photo vue au démarrage
- [ ] Lien ou QR code de préparation : la personne ne saisit que son mot de passe
- [ ] Analyse la nuit, en charge et en Wi-Fi
- [ ] Autorités de certification privées
- [ ] Ménage : mesurer sur de vraies photos la part de celles que la personne garde ; flou de bougé et flou partiel
- [ ] Photos pense-bête : mesurer sur une vraie photothèque de famille la part de celles que la personne garde. Les places de
      parking n'ont presque pas été mesurées (une seule photo trouvée)
- [ ] Personnes rares : mesurer le seuil de 30 photos, choisi à la main ; seules comptent les personnes nommées
- [ ] Garder deux photos d'office quand elles racontent deux choses : à mesurer. Sur 96 séries, 12 ont deux photos gardées ;
      les « attitudes différentes » couvrent les 4 séries de personnes concernées, parmi 16 signalées. Trop peu pour décider
- [ ] Vidéos en double
- [ ] Duels pour les séries incertaines
- [ ] Mois terminés, photo du mois
- [ ] Une fois le tri fini, un souvenir partagé : l'album des plus belles photos de l'année
- [ ] Visiteurs rares (renard, montgolfière, chouette la nuit), si les premiers plaisent
- [ ] Se comparer en famille : scores volontaires dans un album partagé d'Immich (aucun autre serveur)
