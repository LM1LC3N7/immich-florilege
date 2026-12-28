# À faire

## Étape 1 : simulation
- [x] Connexion simple, clé d'API en lecture seule créée automatiquement
- [x] Moteur : candidates, scènes, classement, confiance
- [x] Choix déjà faits, un seul OK pour 10 séries, corrections et résultats
- [x] Démarrage rapide, plein écran à glisser, ordre récent ou « Surprise »
- [ ] Proposer aussi la copie ancienne d'une photo vue au démarrage
- [x] Composition : horizon penché, sujet coupé, place du visage
- [x] Habillage « Formes », couleurs du téléphone
- [ ] Répondre à environ 200 séries sur une vraie photothèque
- [ ] Vérifier le regroupement sur de vraies photos de famille (ligne `apart` du journal)
- [x] Réglage personnel d'après les réponses : mesuré sur 207 séries, 84,5 % → 85,0 % de bons choix. Pas la peine
- [ ] Régler les poids. Cible avant l'étape 2 : aucune photo voulue perdue dans 99 % des `SURE` et 90 % des `LIKELY`
- [ ] Vérifier la détection des yeux fermés sur de vraies photos
- [x] Temps de lecture des visages sur un vrai téléphone : 68 ms par visage (Pixel 8 Pro)

## Étape 2 : application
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
- [ ] Pages de documents : vérifier sur de vraies photos qu'aucune ne passe, et qu'aucune vraie série n'est écartée
- [ ] Essayer avec TalkBack et le texte au plus grand sur un vrai téléphone
- [x] Écarter du téléphone ce qui l'est d'Immich, par empreinte SHA-1, dans la corbeille Android
- [ ] Photos du téléphone : essayer sur un vrai téléphone, et vérifier que l'app Immich ne renvoie pas une photo retirée
- [x] Trier un album ou une période
- [x] Sans Immich : trier les photos du téléphone seul, et passer à Immich plus tard sans refaire le tri
- [x] Un écran d'explication avant chaque autorisation
- [x] Téléphone à l'horizontale et tablettes
- [x] Partir des doublons d'Immich pour une première série plus rapide
- [x] Une page qui explique comment l'application choisit
- [ ] Sans Immich : essayer sur un vrai téléphone, d'abord sur un petit lot
- [x] Sans Immich : prévenir que les visages ne sont pas pris en charge (pas de détecteur, décidé)
- [ ] Vérifier sur une grande photothèque déjà triée que la première série vient vite (`isLikely`)
- [ ] Lien ou QR code de préparation : la personne ne saisit que son mot de passe
- [x] La première recherche continue quand on quitte l'application
- [ ] L'essayer sur un vrai téléphone, écran éteint (Android 17)
- [ ] Analyse la nuit, en charge et en Wi-Fi
- [x] Workflow de release signée et mise à jour depuis l'application
- [x] Actions GitHub fixées par leur empreinte
- [ ] Tester soi-même la mise à jour automatique (docs/release.md) avant de donner l'application
- [ ] Clé de signature, secrets GitHub et releases publiques (docs/release.md)

## Étape 3 : souvenirs et jeu
- [x] Souvenir du jour sur l'accueil
- [x] Récompense après chaque OK, niveaux, trophées, jours de suite
- [ ] Mois terminés, photo du mois
- [ ] Duels pour les séries incertaines
- [x] Trophées avec progression
- [x] Six petits visiteurs et leur carnet des visiteurs
- [ ] Visiteurs rares (renard, montgolfière) et de saison (flocons, chouette la nuit), si les six premiers plaisent
- [ ] Plus tard, se comparer en famille : scores volontaires dans un album partagé d'Immich (aucun autre serveur)
- [ ] Garder deux photos d'office quand elles racontent deux choses : à mesurer. Sur 96 séries, 12 ont deux photos gardées ;
      les « attitudes différentes » couvrent les 4 séries de personnes concernées, parmi 16 signalées. Trop peu pour décider
- [x] Personnes rares. À mesurer : le seuil de 30 photos est choisi à la main, et seules comptent les personnes nommées
- [ ] Une fois le tri fini, un souvenir partagé : l'album des plus belles photos de l'année
- [x] Ménage : captures d'écran, tickets, photos floues
- [ ] Ménage : mesurer sur de vraies photos la part de celles que la personne garde ; flou de bougé et flou partiel
- [ ] Vidéos en double

## Tests
- [ ] Parcours complet de la version minifiée sur un émulateur, avant chaque release (docs/tests.md)
- [ ] TalkBack et très gros texte essayés sur un vrai téléphone

## À voir
- [ ] Connexion OAuth et passkey
- [ ] Autorités de certification privées
