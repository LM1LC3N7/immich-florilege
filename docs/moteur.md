# Le moteur de tri

Module `engine`, en Kotlin pur. Il propose, il n'applique jamais rien.

## 1. Repérer les candidates (sans rien télécharger)

`Candidates` lit seulement les métadonnées et le *thumbhash* (aperçu d'environ 25 octets envoyé par Immich) :

- photos prises à moins de 5 minutes d'écart et d'aspect proche (critère plus large sous 2 minutes) ;
- photos au *thumbhash* presque identique, quelle que soit la date, si la taille, l'appareil ou le nom montrent une copie
  (messagerie, export) ;
- photos qu'Immich tient pour une seule (`duplicateId`, donné avec chaque photo de la liste).

Deux photos de formats différents ne sont jamais rapprochées : elles ne feraient pas une scène.

**L'ordre.** D'abord les groupes prometteurs (`isLikely`) : deux photos au *thumbhash* à moins de 0,2 l'une de l'autre et prises à
moins de 5 minutes, une copie probable, ou un doublon trouvé par Immich. Les autres viennent après, jamais oubliés. Mesuré sur 6
images libres reprises 6 fois par calcul : 0,16 au plus pour une même scène, 0,30 en médiane pour deux images sans rapport.
À l'origine : après une réinstallation sur une photothèque déjà triée, plus de cent groupes comparés de suite sans une seule scène.

**Le départ avec Immich** (`PhotoSource.promising`). La liste complète peut prendre une minute, et les premières pages ne rien
contenir de neuf. En même temps qu'elle, l'application demande les doublons d'Immich et lit 100 photos autour des 8 derniers
endroits où deux photos du même moment vont ensemble (au hasard en mode « Surprise », celui de départ), sauf ce qui est déjà trié. Toute la
rafale est là, pas seulement les deux photos d'Immich. Mesuré sur un vrai Immich de 100 000 photos dont les 40 000 dernières
étaient triées : premier groupe comparé en 1,5 s au lieu de 3,2 s, et 1,2 s au lieu de 15,2 s avec 0,3 s d'attente par page.

**Pourquoi ne pas s'en contenter.** Avec son réglage d'origine (distance de 0,01), Immich ne réunit que 6 de 30 photos reprises à
main levée par calcul, et il réunit deux portraits d'essai de dates et de cadrages différents. Ses groupes sont donc une piste,
jamais une décision : `Grouping` compare toujours les images.

La comparaison commence dès les premières photos connues, pendant que la liste complète se charge : les 250 plus
récentes, ou 100 photos autour de 5 dates au hasard en mode « Surprise ». Un groupe au bord de cette première
liste attend la suite, pour ne pas couper une rafale. Une fois la liste complète, les groupes sont recalculés
(copies à d'autres dates) et remis dans l'ordre choisi.

Un groupe de plus de 40 photos est coupé là où il s'est passé le plus de temps, jamais au milieu d'une rafale.

Sont écartés : les piles déjà faites (non demandées au serveur, dont la recherche ne les signale pas), les panoramas, les paires RAW + JPEG.

## 2. Séparer ce qui raconte autre chose

`Grouping` compare les aperçus. Une photo entre dans une scène si elle ressemble **en moyenne** assez à ses photos et
ne raconte autre chose qu'aucune d'elles : une seule paire un peu faible ne coupe plus la scène en deux. Deux photos restent séparées si changent : le contenu, le moment (plus de 10 minutes), le format,
les personnes, le cadrage (taille du visage ou focale × 1,5), le lieu (150 m) ou le texte visible.

Ressemblance demandée : 0,6 jusqu'à 10 secondes d'écart, 0,65 jusqu'à 2 minutes, 0,75 ensuite ; 0,1 de moins si Immich
reconnaît les mêmes personnes. Une paire peut être 0,15 en dessous si l'ensemble tient. Mesuré sur 6 images libres
reprises « à main levée » par calcul (décalage, angle, rapprochement, déformation), 4 fois chacune, à 40 secondes
d'écart et avec un visage reconnu : 19 groupes avec les anciens seuils (0,72 puis 0,85, toutes les paires), 6 avec les
nouveaux. Deux images sans rapport ne dépassent pas 0,21. À confirmer sur de vraies photos : le journal compte ce qui
sépare des photos qui se suivent (`apart`).

Personnes : un visage sans nom peut être celui qui manque, et autour d'une table (4 personnes ou plus) une absence sur
quatre est admise, car une tête tournée n'est pas toujours vue. Une personne à la place d'une autre sépare toujours,
sauf sur deux images presque identiques.

Sans visage, les détails sont aussi comparés morceau par morceau : deux dessins posés sur la même table se
ressemblent dans l'ensemble, pas dans le détail. Il faut 55 % de morceaux communs, et 80 % pour parler de copie.
Sur des dessins de synthèse, deux dessins différents en ont au plus 48 %, le même repris à main levée au moins 63 %.

Deux captures d'écran ne vont ensemble que si elles sont identiques, à une horloge ou une icône près (moins de
0,5 % de l'image) : la suite d'un tableau a les mêmes lignes aux mêmes places, seuls les mots changent. Une capture
se reconnaît à son nom, ou au format PNG sans appareil photo.

**Pages de documents** (`Paper`, `Grouping.isPage`) : elles ne vont jamais ensemble, même presque identiques, car chacune compte.
Une photo sans visage est une page si on y lit au moins 30 mots différents (texte d'Immich), ou si elle en a l'allure : un fond clair
et uni, de fines marques sombres sur au moins 35 % de l'image. Cette allure sert quand personne n'a lu le texte : sur le téléphone seul,
ou sans lecture de texte dans Immich. Mesuré sur 32 pages simulées (lettres, formulaires, livres, écriture à la main), reprises à
main levée, et 1 vraie : 0,44 au moins ; sur 36 autres images : 0,26 au plus, dont un gros
plan de quelques mots, qui n'est donc pas pris pour une page. La ressemblance ne suffisait pas : deux pages différentes ont
jusqu'à 92 % de morceaux communs, autant que la même page reprise. Deux photos de la même page restent donc toutes les deux ;
seule la copie exacte, ou réduite avec 90 % des mots, est une photo de trop.

Les copies d'une même image comptent pour une seule photo, représentée par le plus grand fichier. Une version
réduite (moins de 2 Mpx, au moins 4 fois plus petite) ou un fichier au moins 3 fois plus léger est une copie quelle que soit sa date : elle ne coupe donc
plus en deux la scène de son original. Un même nom avec un numéro d'appareil (`DSC_0110`) et les mêmes dimensions aussi, même si la date a changé :
un appareil donne un autre nom à une autre prise. L'image doit toujours se ressembler autant.

**Couleurs retouchées** (`isRetouched`) : la même image à une autre date n'est réunie que si Immich la reconnaît **et** que tout
le détail est à sa place (97 % des morceaux, ressemblance de 0,8). Mesuré sur 6 images : au moins 100 % et 0,86 avec les
couleurs changées, au plus 92 % quand la photo est reprise. Les groupes déjà comparés avant cette règle ne sont pas repris :
`RULES` n'a pas été augmenté, pour ne pas tout recommencer sur une grande photothèque.

Un bracketing d'exposition reste entier.

## 3. Choisir la meilleure

`Ranking` note chaque photo **par rapport aux autres de la scène** : un bébé qui dort ou des yeux
naturellement plissés ne pénalisent donc personne.

| Critère | Poids |
|---|---|
| Yeux ouverts (la personne la moins bien lotie compte) | 0,31 |
| Netteté des visages | 0,24 |
| Exposition | 0,10 |
| Sourire | 0,09 |
| Cadrage : visage, ou sujet, non coupé | 0,06 |
| Regard de face | 0,04 |
| Place du visage | 0,05 |
| Équilibre | 0,05 |
| Horizon | 0,04 |
| Définition | 0,02 |

À partir de 85 % de la netteté de la meilleure, une photo est tenue pour nette : l'écart restant ne compte plus que pour
3 % de ce critère. Entre deux photos nettes, c'est donc la composition qui décide. Rejoué sur 77 réponses réelles, un
écart totalement ignoré faisait passer l'accord de 70 à 61, d'où ces 3 %, qui départagent les ex æquo. L'équilibre n'a pas
pu être rejoué : il n'était pas mesuré.

Un critère illisible sur une seule photo de la scène est ignoré pour toutes, et son poids passe sur la netteté.
C'est le cas des visages, de l'horizon et du sujet.

Si une photo a au moins 4 fois moins de pixels qu'une autre, la définition pèse 0,15 et la netteté générale est
mesurée sur des versions de même taille : une image réduite paraît plus nette que son original.

### Composition

La composition mesure cinq choses sur l'aperçu, sans réseau. Celles du visage viennent du modèle des visages ; les autres, des pixels :

- **Horizon** : angle de la plus longue ligne presque horizontale (transformée de Hough, ±12°), si elle couvre au
  moins un tiers de l'image. Il est comparé à la photo la plus droite de la scène : un mur vu de biais penche
  partout et ne coûte rien. En dessous d'un degré d'écart, rien n'est compté.
- **Sujet** : la plus grande zone dont la couleur tranche. Elle ne compte que si elle est la même sur toutes les
  photos et entière sur au moins une ; sinon c'est sans doute un morceau de décor.
- **Place du visage** : trop bas, collé en haut ou sur un côté. Au centre ou sur un tiers, c'est pareil : le style
  n'est pas jugé.
- **Place devant le regard** : une tête nettement tournée doit avoir plus de vide devant elle que derrière. Le sens vient de la place du nez
  entre les joues, déjà connue : aucun calcul de plus. De face, au centre, ou à plusieurs qui se regardent, rien n'est compté. Elle est dans
  le même critère que la place du visage : la pire des deux compte.
- **Équilibre** : où sont les détails. Tous d'un côté, ou nombreux le long des bords (donc coupés), la note baisse. Toujours
  mesurable, il est comparé à la photo la mieux équilibrée de la scène.

Ce sont des défauts, mesurés **par rapport aux autres photos de la scène** : une série où toutes sont ratées n'en a aucun. L'écran écrit donc
« aucun défaut net » et non une note : 100 sur 100 a été lu comme « belle photo » (30 décembre 2026).

Pas mesuré : nombre impair d'éléments, spirale, tiers stricts, lignes de fuite, symétrie, cadre dans le cadre, profondeur, accord des couleurs,
portrait en pied, à mi-jambe ou à la taille. Ce sont des styles, presque identiques entre deux photos d'une même scène ; les portraits
demanderaient de reconnaître un corps, donc un modèle de plus sur le téléphone.

**La recherche d'Immich par le sens ne sait pas juger.** Mesuré le 30 décembre 2026 avec `ViT-B-16-SigLIP2__webli` (d'office en 4.0) : 80 photos
publiques (picsum.photos), chacune comparée à elle-même abîmée. Part des cas où la photo intacte est classée devant, 50 % étant le hasard :

| Phrase cherchée | Penchée de 6° | Décalée à droite / à gauche | Sujet trop bas | Floue | Sombre |
|---|---|---|---|---|---|
| « a beautiful, well composed photo » | 52 | 49 / 65 | 32 | 6 | 49 |
| « a photo with good composition, subject well framed » | 52 | 34 / 40 | 41 | 29 | 69 |
| « a badly framed photo » (la moins proche devant) | 64 | 51 / 54 | 61 | 92 | 36 |

Seul le flou est vu, et la phrase « belle photo » préfère la photo floue. Les mesures de l'application le voient déjà mieux. Le modèle d'Immich sert donc
à trouver des sujets (pense-bête, personnes), pas à choisir entre deux photos. Une recherche n'en donnerait d'ailleurs que l'ordre, sans note.

**Même image, même note.** Immich cherche les visages dans chaque fichier, séparément : dans deux versions d'une photo, il peut en voir un de plus, ou en
placer un contre le bord. La composition passait alors de 100 à 45 (signalé le 30 décembre 2026). `Grouping.withSameFaces` donne les mêmes
visages aux photos qui montrent la même image, avant de lire les yeux et les sourires.

Son poids est de 0,20 avec des visages. Elle départage des photos nettes, ne rattrape pas des
yeux fermés, et ne suffit jamais à elle seule à dire un retrait sûr.

Un retrait n'est dit sûr que si l'écart atteint 0,08 **et** qu'une raison claire existe. Les
favoris, les photos notées, les retouches et les photos avec une légende ne sont jamais proposés. Une photo illisible non plus.

| Confiance | Sens |
|---|---|
| `SURE` | copies d'une même image |
| `LIKELY` | une photo nettement meilleure, avec sa raison |
| `UNSURE` | pas de gagnante nette |

**Une photo est toujours choisie** (`Advice.chosen`), même quand les autres sont très proches : c'est ce que garde
un simple OK. L'écran signale alors « À vérifier : deux photos se valent ». Restent en plus les favoris, les photos notées, retouchées
ou avec une légende et les séries d'expositions. Les retraits sûrs (`remove`) restent distingués dans les résultats.

Chaque photo garde son détail (`Detail`) : verdict et points par critère, affichables dans l'application et
présents dans les résultats envoyés.

### Ce que la personne a déjà dit
Le moteur ne sait pas pourquoi une photo compte. Il se fie donc à ce qui a été fait dans Immich :
- favorite, notée, retouchée ou avec une légende : jamais retirée. Les mots que certains appareils écrivent d'office
  (« OLYMPUS DIGITAL CAMERA »...) ne comptent pas (`Exif.hasCaption`) ;
- rangée dans une pile : jamais proposée, et vérifiée de nouveau juste avant la corbeille ;
- dans un album où la meilleure n'est pas : gardée elle aussi (`KEPT_ALBUM`), la mieux notée s'il y en a plusieurs. Sauf si elle est
  presque identique à une photo déjà gardée (`Grouping.looksSame`, et moins de 0,08 d'écart) : une seule suffit, elle prend la
  place de l'autre dans ses albums.

Une personne **nommée** dans Immich et présente sur 30 photos ou moins est « rare » : jusqu'à deux photos de plus sont gardées
parmi celles qui valent presque la meilleure (`KEPT_RARE`). Une personne sans nom ne compte pas : les inconnus de
l'arrière-plan sont rares eux aussi. Seuils choisis à la main, à mesurer.

Quand les visages changent d'attitude (tournés de 0,2 ou sourire différent de 0,5, `Advice.isVaried`), l'écran le signale sans
changer le choix. Mesuré sur 96 séries réelles : 12 ont deux photos gardées, dont 4 avec des personnes ; le signal couvre
ces 4, sur 16 séries signalées. Seuils choisis sur ces mêmes réponses, à confirmer sur de nouvelles.

### Photos en double (`CopySearch`, `Candidates.copies`)

Le tri ne compare que ce qui n'est pas encore trié : une copie de 96 ko gardée un jour ne rencontrait plus jamais l'original de 1,5 Mo daté
d'un autre jour. Une fois par jour, toute la photothèque est donc relue, photos triées comprises, après la liste des photos à trier. Ce qui est trouvé se mêle
aux séries, une sur cinq au plus, et jamais au milieu de la série affichée. Pas pour un album ou une période choisis.

1. **Les candidates**, sans rien télécharger : même forme, petite empreinte (thumbhash) à 0,12 au plus ou même groupe pour Immich, et un signe
   qu'un fichier a été enregistré de nouveau (`isSavedAgain`) : taille réduite, appareil photo perdu, ou fichier au moins 3 fois plus léger.
2. **Les vignettes** écartent presque tout : en dessous de 0,94 de ressemblance, ce n'est pas la même.
3. **Les aperçus** confirment : la règle des copies, ou, pour un fichier bien plus pauvre, 0,96 de ressemblance et 90 % des détails. Mesuré sur
   7 photos : au moins 0,984 et tous les détails en qualité JPEG 10 %, au plus 0,87 entre deux prises d'une même scène.

La meilleure version (`Ranking.bestCopy`) est la plus grande, sauf si elle est trop compressée : moins de 0,05 octet par pixel, à côté d'un
fichier 3 fois plus lourd. Une favorite n'est jamais retirée. Ce qui reste n'est ni étiqueté ni compté comme trié (`Decision.sorts`) : il peut
encore être comparé aux autres photos de sa scène. Une paire comparée ne l'est plus ensuite, une paire gardée ne revient pas.
Limite : une page de document sans texte lu par Immich n'est jamais proposée. Pas encore sur le téléphone seul.

### Photos à retirer seules (ménage)
Ici rien ne reste à la place de la photo : dans le doute, elle n'est pas proposée.

| Quoi | Comment |
|---|---|
| Captures d'écran | Nom du fichier et aucun appareil photo ; plus de 30 jours |
| Tickets, factures | Texte lu par Immich : au moins 3 mots de caisse et 3 prix ; plus de 2 ans |
| Photos ratées | Aucun endroit net dans toute l'image (`Quality.isBlurred`) |
| Images reçues par message | Nom donné par WhatsApp, Signal ou Messenger, aucun appareil photo ; de 3 à 29 mots lus, aucun pour la famille ; plus de 6 mois |
| Photos pense-bête | Recherche d'Immich par le sens, puis texte lu ; prises par un appareil photo, plus de 6 mois (`Reminders`) |
| Vidéos en double | Les candidates : même groupe de doublons pour Immich, ou durée et petite vignette proches (voir plus bas). Puis trois images prises aux mêmes instants dans les deux vidéos : toutes doivent être les mêmes. La plus grande reste |
| Vidéos très proches | Même groupe pour Immich ; sinon filmées à 10 minutes d'écart au plus, avec des vignettes qui se ressemblent comme deux photos d'une série (0,75). Tout reste, sauf ce que la personne touche |
| Vidéos très courtes | Moins de 3 secondes, sauf la partie animée d'une photo : même nom qu'une photo prise à moins d'un jour (l'heure d'une vidéo est souvent en temps universel). Immich cache lui-même celles qu'il a reliées |
| Enregistrements d'écran | Nom du fichier ; plus de 30 jours |
| Vidéos reçues par message | Nom donné par la messagerie ; plus de 6 mois |
| Vidéos les plus lourdes, mois par mois | Aucun choix : tout reste, sauf ce que la personne touche |

### Vidéos en double (`FilmCopies`, `FilmSearch`)

1. **Les candidates**, sans rien télécharger : même forme, et l'un de ces signes. Filmées au même moment (2 s) : durée à 1 s près. À une autre
   date : taille différente ou même nom, et soit le même groupe pour Immich (durée à 1 s près), soit durée à 0,2 s près et petites vignettes
   très proches. Une caméra de porte filme chaque jour la même vue pendant le même temps : la règle « taille différente ou même nom » l'écarte.
2. **Les images décident** : à 15, 50 et 85 % de la durée. Si l'une a perdu son début ou sa fin, les mêmes instants sont cherchés des deux
   façons. Une seule image différente, et ce n'est pas une copie ; cette réponse est gardée pour les jours suivants.
3. **Vidéo illisible sur le téléphone** : proposée seulement si Immich la met dans le même groupe et que la durée est la même à 0,2 s près.

Immich ne suffit pas : il compare par le sens une seule image de chaque vidéo. Sur le serveur d'essai, il a mis dans le même groupe un film
de 10 secondes et ses 5 premières secondes, et n'a pas vu une copie coupée d'une seconde.

Mesuré sur 6 films de 10 secondes (séquences publiques « derf » de Xiph) : 0,985 au moins entre un film et sa copie en 176 points de large,
très compressée ; 0,55 au plus entre deux films sans rapport. Seuil à 0,96. Entre les deux moitiés d'un même film, de 0,39 à 0,99 selon que
la caméra bouge ou non : deux prises d'un présentateur immobile restent des sosies, d'où les autres conditions. Une vidéo toute noire n'est
jamais une copie. À confirmer sur une vraie photothèque.

Seuls les morceaux qui contiennent ces images sont lus (`Film`, par morceaux de 1 Mo), dans la version qu'Immich a préparée quand elle existe.
Les deux vidéos sont lues en même temps. Pas plus : un téléphone a peu de décodeurs, et une image refusée faute de décodeur ferait manquer
une copie. Pour la même raison, une image qui manque est redemandée une fois, seule.

La recherche continue tant que cette page est ouverte et l'application à l'écran, sans attendre les réponses (`Tidying`).
L'écran reste donc allumé pendant ce temps, 10 minutes au plus sans réponse.

Netteté mesurée sur 15 images : 12,7 ou plus quand elles sont nettes, 3,8 ou moins avec un flou de 0,6 % du côté ; seuil à 4.
La vignette (3 Ko) suffit à reconnaître une photo nette : au-dessus de 14, l'aperçu n'est pas téléchargé. Sur ces 15 images,
15,8 ou plus quand elles sont nettes, 12,6 ou moins avec un flou de 0,6 %. Mesuré sur un serveur : 88 ms par photo avant, 4 ms
après. Un fichier lourd pour sa taille n'est pas flou : il n'est même pas téléchargé. Le flou de bougé, net dans un sens, échappe
encore à cette mesure.

#### Photos pense-bête : où s'arrêter
La recherche d'Immich range **toutes** les photos de la plus proche à la plus lointaine, sans dire à quelle distance. « Une
étiquette de prix » donne donc toujours des photos, même sans aucune étiquette. Une distance fixe ne vaudrait que pour un modèle.

Immich donne la suite d'une page avec un curseur : la distance de sa dernière photo. Il accepte le même curseur avec d'autres
mots. Pour chaque sujet (étiquettes, écrans, places de parking, tableaux, voiture dans un parking couvert), par pages de 50 :

1. la dernière photo de la page fixe la limite ;
2. la photo doit être dans cette limite pour le sujet dit de deux façons ;
3. elle doit être **hors** de cette limite pour 30 choses que l'on garde (`DEAR`) : personnes, lettres, recettes, échographies,
   tombes, dessins, œuvres, plats... Elle est donc plus proche du pense-bête que de chacune ;
4. Immich a lu dessus au moins deux mots ou un chiffre, mais moins de 30 mots (une page), et rien qui dure : passeport, mot de
   passe, ordonnance, garantie, naissance... ;
   Pour la voiture dans un parking, aucun mot n'est nécessaire : une page ou un mot qui dure l'écarte quand même ;
5. la première page où rien ne reste arrête le sujet.

La dernière page de la photothèque n'est jamais montrée : rien ne dit à quelle distance elle est. Avec moins de 50 photos, il n'y
a donc rien. Au plus 36 questions par page, aucune par photo de la photothèque ; plus une par photo restante, pour son texte.

Si Immich change le sens du curseur, tout reste dehors. Recherche ou lecture du texte éteinte : la ligne n'est pas dans le menu.
Aucune autorisation de plus (`asset.read`).

**Mesuré** sur un vrai Immich 4.0.1, avec 2 352 photos publiques (Open Images, étiquettes d'Open Food Facts, tableaux blancs),
**pas sur les photos d'une famille** :

| Modèle de recherche | Montrées | Étiquettes, sur 120 | Tableaux blancs, sur 21 | Montrées sans pense-bête connu |
|---|---|---|---|---|
| `ViT-B-16-SigLIP2__webli` (d'office en 4.0) | 80 | 33 | 14 | 9 sur 1 960, presque toutes des écrans |
| `ViT-B-32__openai` (d'office avant) | 107 | 43 | 19 | 26 sur 1 960 : emballages, bouteilles, un jean vu de dos... |

Dernière colonne : les mêmes photos, sans celles d'étiquettes, de tableaux ou d'écrans. L'ancien modèle se trompe plus : une
photo d'objet peut être montrée. Beaucoup de pense-bête ne sont pas trouvés, c'est voulu. Durée sur cette machine : 2 à 7 secondes en tout, plus le chargement du modèle (15 s).

**Parkings**, mesurés ensuite en ajoutant 100 photos de parkings couverts et 100 de parkings à étages ou en plein air (SUN397) :

| Modèle de recherche | Parkings couverts, sur 100 | Autres parkings, sur 100 | Autre chose, sur 2 352 |
|---|---|---|---|
| `ViT-B-16-SigLIP2__webli` | 78 | 17 | 1 (un hall en béton) |
| `ViT-B-32__openai` | 68 | 9 | 2 (le même hall, une voiture dans un garage) |

Avant, avec le seul numéro de place à lire, 5 parkings couverts étaient montrés. Trois phrases écartent les photos où la voiture est le
sujet (`Subject.but`) ; la seconde ligne a été mesurée sans elles, elles ne peuvent qu'en retirer. La phrase a été choisie parmi quatre sur
ces mêmes photos. Les images reçues par message n'ont été mesurées sur aucune vraie photothèque.

Les phrases de `DEAR` ont été choisies en regardant ces mêmes photos : sur d'autres, le résultat sera sans doute moins bon. Les
limites de 30 mots et de six mois sont choisies à la main.

## Lire les pixels une seule fois

L'empreinte, la netteté, la composition et la recherche de pages partent de dix versions réduites de la même image. `Measures.of` les
remplit ensemble, ligne par ligne (`Grids`), au lieu de relire l'image dix fois. Sur un serveur, avec une image de 1920 x 1440 :
72 ms avant, 35 ms après (médianes de 60 tours, trois essais) ; il en reste 19 pour les pixels, le reste est le calcul lui-même. Pas
encore mesuré sur un téléphone.

Le résultat est identique au bit près, et `MeasuresTest` le compare à une copie de l'ancien calcul : tous les seuils ont été
mesurés avec lui. Donc pas de `Double`, pas d'entiers, pas de petite version tirée d'une plus grande.

## 4. Lire les visages

Immich dit où sont les visages. Le module `faces` y lit les yeux et le sourire avec deux petits modèles
publiés par Google (Apache 2.0), sans la bibliothèque habituelle, MediaPipe Tasks, qui envoie des statistiques
d'usage à Google.

`Network.kt` les exécute en Kotlin. Il remplace ONNX Runtime, soit 29 Mo de code natif pour une vingtaine
d'opérations simples ; les tests comparent leurs résultats. Les poids sont sur 16 bits, comme dans les fichiers de
Google, sans perte. Un visage prend 68 ms sur un Pixel 8 Pro, avec les mêmes valeurs qu'ONNX Runtime sur dix séries
réelles. C'est plus lent qu'en natif, mais seules les photos qui forment une série sont lues, et seulement leurs
visages principaux. Le journal donne le nombre de visages et le temps passé.

## Limites connues

- Poids et seuils choisis à la main, pas encore réglés sur de vraies photothèques.
- La lecture des yeux fermés est à confirmer sur de vraies photos.
- Un changement de pose ou d'expression sur un fond identique n'est pas vu comme « autre chose ».
- Une copie ancienne d'une photo déjà proposée au démarrage n'est plus montrée à côté d'elle : elle est gardée.
- « Le plus de semblables » se fonde sur les candidates, avant la comparaison des images.
- Composition : un horizon flou ou caché n'est pas trouvé, un sujet de la couleur du décor non plus. Seule l'image
  entière est jugée, pas l'arrière-plan.
- Les vidéos sont ignorées.
