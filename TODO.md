# À faire

## Avant de donner l'application aux proches

Sur de vraies photos de famille :

- [ ] Vérifier le regroupement (ligne `apart` du journal)
- [ ] Pages de documents : vérifier qu'aucune ne passe, et qu'aucune vraie série n'est écartée
- [ ] Vérifier la détection des yeux fermés
- [ ] Répondre à environ 200 séries, puis régler les poids. Cible : aucune photo voulue perdue dans 99 % des `SURE` et 90 % des
      `LIKELY`

Sur un vrai téléphone :

- [ ] Essayer avec TalkBack et le texte au plus grand
- [ ] Refaire l'essai avec une personne qui découvre, avec les cartes à glisser et l'adresse d'abord
- [ ] Photos du téléphone : essayer la corbeille, et vérifier que l'app Immich ne renvoie pas une photo retirée

## Avant de l'annoncer à la communauté

- [x] SSO : essayé sur un vrai téléphone
- [ ] Sans Immich : essayer sur un vrai téléphone, d'abord sur un petit lot
- [ ] Essayer la première recherche écran éteint, sur un vrai téléphone (Android 17)
- [ ] Vérifier sur une grande photothèque déjà triée que la première série vient vite (`isLikely`)
- [ ] Parcours complet de la version minifiée sur un émulateur, puis avant chaque release ([docs/tests.md](docs/tests.md))
- [ ] Photos animées dont le clip serait perdu : le montrer et marquer la série « À vérifier »
- [ ] Nom du dépôt (`immich-...`) : prévenir l'équipe d'Immich
- [ ] Liste des licences dans l'application
- [x] Captures d'écran dans le README
- [ ] Une phrase sur l'usage de l'IA

## Version web pour iPhone ([docs/web.md](docs/web.md))

- [x] Prototype en lecture seule, avec les écrans d'Android
- [ ] L'essayer sur un vrai iPhone (iOS 18.2 ou plus), avec `?times`
- [ ] Ensuite seulement : corbeille, SSO, image de conteneur, construction dans la CI, test automatique des écrans

## Plus tard

- [ ] Lire les points d'une photo en un seul passage au lieu de dix (`Raster`), avec les mêmes résultats

- [ ] Proposer aussi la copie ancienne d'une photo vue au démarrage
- [ ] Lien ou QR code de préparation : la personne ne saisit que son mot de passe
- [ ] Analyse la nuit, en charge et en Wi-Fi
- [ ] Autorités de certification privées
- [ ] Ménage : mesurer sur de vraies photos la part de celles que la personne garde ; flou de bougé et flou partiel
- [ ] Personnes rares : mesurer le seuil de 30 photos, choisi à la main ; seules comptent les personnes nommées
- [ ] Garder deux photos d'office quand elles racontent deux choses : à mesurer. Sur 96 séries, 12 ont deux photos gardées ;
      les « attitudes différentes » couvrent les 4 séries de personnes concernées, parmi 16 signalées. Trop peu pour décider
- [ ] Vidéos en double
- [ ] Duels pour les séries incertaines
- [ ] Mois terminés, photo du mois
- [ ] Une fois le tri fini, un souvenir partagé : l'album des plus belles photos de l'année
- [ ] Visiteurs rares (renard, montgolfière) et de saison (flocons, chouette la nuit), si les six premiers plaisent
- [ ] Se comparer en famille : scores volontaires dans un album partagé d'Immich (aucun autre serveur)

## Fait

### Simulation

- [x] Connexion simple, clé d'API en lecture seule créée automatiquement
- [x] Moteur : candidates, scènes, classement, confiance
- [x] Choix déjà faits, un seul OK pour 10 séries, corrections et résultats
- [x] Démarrage rapide, plein écran à glisser, ordre « Surprise » (par défaut) ou récent
- [x] Composition : horizon penché, sujet coupé, place du visage
- [x] Habillage « Formes », couleurs du téléphone
- [x] Réglage personnel d'après les réponses : mesuré sur 207 séries, 84,5 % → 85,0 % de bons choix. Pas la peine
- [x] Temps de lecture des visages sur un vrai téléphone : 68 ms par visage (Pixel 8 Pro)

### Application

- [x] Connexion par SSO (OAuth), dans le navigateur
- [x] Corbeille Immich, étiquette « Florilège », report des albums, reprise après coupure
- [x] Annuler plusieurs OK de suite
- [x] Refuser si la corbeille du serveur est désactivée
- [x] Essayer la corbeille sur un vrai téléphone : 20 séries, 17 photos à la corbeille
- [x] Retrouver le nombre de photos triées après une réinstallation (les photos gardées ; celles retirées sont inconnues)
- [x] Écran « Corbeille » pour reprendre une photo sans ouvrir Immich
- [x] Audit d'ergonomie (`docs/audit-ux.md`, demande de fusion n° 2) : points 1 à 8, 10 et 17, et les quatre décisions
- [x] Audit d'ergonomie : les autres points P2 et P3, et le tableau des intitulés (sauf la transition du retour, point 35)
- [x] Deuxième audit d'ergonomie (`docs/audit-ux.md`) : points 39 à 61 et le tableau des intitulés
- [x] Ne jamais proposer les pages d'un document
- [x] Écarter du téléphone ce qui l'est d'Immich, par empreinte SHA-1, dans la corbeille Android
- [x] Trier un album ou une période
- [x] Sans Immich : trier les photos du téléphone seul, et passer à Immich plus tard sans refaire le tri
- [x] Un écran d'explication avant chaque autorisation
- [x] Téléphone à l'horizontale et tablettes
- [x] Partir des doublons d'Immich pour une première série plus rapide
- [x] Une page qui explique comment l'application choisit
- [x] Sans Immich : prévenir que les visages ne sont pas pris en charge (pas de détecteur, décidé)
- [x] La première recherche continue quand on quitte l'application
- [x] Workflow de release signée et mise à jour depuis l'application
- [x] Actions GitHub fixées par leur empreinte
- [x] Clé de signature, secrets GitHub et dépôt public (docs/release.md)
- [x] Tester soi-même la mise à jour automatique : de la 0.2.0 à la 0.2.1, sur un vrai téléphone

### Souvenirs et jeu

- [x] Souvenir du jour sur l'accueil
- [x] Récompense après chaque OK, niveaux, trophées, jours de suite
- [x] Trophées avec progression
- [x] Six petits visiteurs et leur carnet des visiteurs
- [x] Personnes rares
- [x] Ménage : captures d'écran, tickets, photos floues
