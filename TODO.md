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
- [ ] Régler les poids. Cible avant l'étape 2 : aucune photo voulue perdue dans 99 % des `SURE` et 90 % des `LIKELY`
- [ ] Vérifier la détection des yeux fermés sur de vraies photos
- [x] Temps de lecture des visages sur un vrai téléphone : 68 ms par visage (Pixel 8 Pro)

## Étape 2 : application
- [ ] Relier le OK (déjà en place) aux corbeilles
- [ ] Annuler plusieurs OK de suite, pas seulement le dernier
- [ ] Corbeille Immich (`duplicates/resolve` reporte albums, favoris et tags ; encore « Alpha » en 4.0.1)
- [ ] Trier aussi les photos du téléphone, et supprimer des deux côtés en une seule validation :
  - lire la galerie (`READ_MEDIA_IMAGES`) et relier chaque photo à sa copie Immich par son empreinte SHA-1
  - mettre à la corbeille Android (`MediaStore.createTrashRequest`, confirmation du système, 30 jours)
  - montrer simplement où est la photo : téléphone, Immich ou les deux
  - photo présente seulement sur le téléphone : prévenir qu'elle n'est pas sauvegardée avant de la retirer
  - annuler doit restaurer des deux côtés, même si l'un des deux a échoué
  - vérifier que la sauvegarde de l'app Immich ne renvoie pas une photo retirée
- [ ] Refuser de trier si la corbeille du serveur est désactivée
- [ ] Lien ou QR code de préparation : la personne ne saisit que son mot de passe
- [ ] Analyse la nuit, en charge et en Wi-Fi
- [x] Workflow de release signée et mise à jour depuis l'application
- [ ] Avant la première release : fixer les actions GitHub de `release.yml` par leur empreinte (elles côtoient la clé)
- [ ] Clé de signature, secrets GitHub et releases publiques (docs/release.md)

## Étape 3 : souvenirs et jeu
- [x] Souvenir du jour sur l'accueil
- [x] Récompense après chaque OK, niveaux, trophées, jours de suite
- [ ] Mois terminés, photo du mois
- [ ] Duels pour les séries incertaines

## Tests
- [ ] Parcours complet de la version minifiée sur un émulateur, avant chaque release (docs/tests.md)
- [ ] TalkBack et très gros texte essayés sur un vrai téléphone

## À voir
- [ ] Connexion OAuth et passkey
- [ ] Autorités de certification privées
