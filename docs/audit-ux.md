# Audit de l'expérience utilisateur

Deux audits, dans un seul fichier. Le **deuxième** porte sur la version de test 30 (`29ea1c7`) : il est fait dans la version 31.
Le [premier](#premier-audit-fait), sur les versions 27 à 29, est fait.

- **P1** : on peut perdre quelque chose, se tromper ou rester bloqué. À faire avant de donner l'application.
- **P2** : on comprend mal ou on hésite.
- **P3** : finitions.

Les chemins partent de `app/src/main/kotlin/co/milcent/florilege/`.

## Deuxième audit : version 30

Fait le 28 décembre 2026, en relisant le code de tous les écrans et tous les textes, en regardant les images, puis en
mesurant. Les numéros de ligne sont ceux de `29ea1c7`. Rien n'a été essayé sur un vrai téléphone, ni avec TalkBack, ni sur
de vraies photos.

**À retenir** : les points 1 à 38 tiennent, et l'application est claire. Ce qui reste de grave tient presque tout au **double
appui** : dans une série ouverte, le deuxième appui décide pour des photos que la personne n'a pas vues.

### Vérifié, à ne pas toucher
- 295 tests des quatre modules : aucun échec, 10 sautés.
- Contrôleur d'accessibilité de Google : 9 779 contrôles sur 136 écrans, aucune erreur, aucun avertissement, aucune note.
- Aucun texte coupé, aucun sous 12 sp, un retour visible partout sauf sur l'accueil et le premier écran, et le geste de
  retour remonte toujours d'un seul niveau.
- Android Lint avec toutes ses règles, plus celles de Slack pour Compose : 38 remarques, toutes internes au code.
- LanguageTool sur 502 textes français et 465 anglais : aucune faute réelle. Mêmes clés dans les deux langues, aucun texte
  inutilisé, aucun « je » dans ce que l'on touche. Lisibilité de Kandel et Moles : 93 sur 100 en moyenne.
- Double appui rejoué 491 fois (0,3 et 0,7 s) sur les boutons de 18 écrans, en trois tailles. L'OK, le bravo et l'accueil
  après « Ça suffit » sont bien protégés par `LOOK`. Les autres écrans ne le sont pas : points 39 à 41 et 44.

### P1

- [x] **39. Dans une série ouverte, un double appui décide aussi pour la série suivante, jamais vue.** Le deuxième appui sur
  « N'en garder aucune », 0,3 ou 0,7 s après le premier, tombe sur le même bouton de la série suivante : elle passe à
  0 gardée. Même chose avec « Les garder toutes » et « Garder ce choix » (`decide`, `SceneScreen.kt:103`). Mesuré sur les
  trois tailles. La personne voit la série 3 et ne sait pas que la 2 est décidée.
  → La même attente que pour l'OK (`LOOK`) sur ces trois boutons, à chaque nouvelle série. Les photos, « Agrandir » et les
  flèches ‹ › répondent tout de suite : elles ne décident rien pour la série d'à côté.
  *Contrôle : deux appuis à 0,3 puis 0,7 s sur chacun des trois boutons ne changent que la série affichée au premier.*

- [x] **40. Sur la dernière série, le même double appui valide les 10 séries.** Après la dernière, on revient à la liste, et
  « OK pour ces 10 séries » est à la même place. L'OK y compte tout de suite, exprès (`SeriesScreen.kt`, « Coming back from a
  scene is not another series »). Mesuré : « N'en garder aucune » deux fois donne `0 gardée`, puis les 10 séries validées.
  Avec une seule série dans la liste, c'est le cas à chaque fois.
  → Redonner `LOOK` à l'OK quand on revient par une décision. Au retour par la flèche, l'OK peut compter tout de suite.
  *Contrôle : le même double appui sur la dernière série, et sur une liste d'une seule série, ne valide rien.*

- [x] **41. « Fermer » est juste au-dessus de « N'en garder aucune ».** En plein écran, deux appuis sur « Fermer »
  (`PhotoViewer.kt:208`) ferment la photo, puis touchent « N'en garder aucune » : la série passe à 0 gardée et l'on se
  retrouve sur la suivante. Mesuré sur le téléphone et le petit téléphone.
  → `LOOK` au retour du plein écran, et « Fermer » ailleurs que sur cette place : en haut à gauche, comme tous les retours.
  *Contrôle : aucun bouton du plein écran ne recouvre un bouton qui décide.*

- [x] **42. Un OK peut jeter des photos jamais montrées.** Une carte montre 3 photos (`TILES`, `SeriesScreen.kt:300`). Au-delà,
  un petit « +5 » dit seulement qu'il y en a d'autres. Pour 10 séries de 8 photos : 70 photos partent, dont 50 que rien
  n'a montrées. La règle du projet dit « never more than what is on screen ».
  → Décidé (E) : toutes les photos sur la carte jusqu'à 9, la gardée en grand et les autres en vignettes dessous ; au-delà,
  un vrai bouton « Voir les 14 photos » à la place du « +5 ».
  *Contrôle : pour une série de 3 à 9 photos, la carte contient autant d'images que de photos.*

### P2

- [x] **43. « Encore N séries plus bas » disparaît quand on en a le plus besoin.** `below in 1..<series.size`
  (`SeriesScreen.kt:154`) exclut le cas où aucune carte n'est assez visible. Sur 360 × 640 avec le texte à 200 %, on lit « OK
  pour ces 10 séries » sous une demi-photo, sans aucun avertissement.
  → Distinguer « pas encore mesuré » (rien) de « aucune vue » (« Encore 10 séries plus bas »).
  *Contrôle : à 200 % sur 360 × 640, la phrase est là avant de faire défiler.*

- [x] **44. Les autres doubles appuis qui surprennent.** Mesurés, moins graves car rien ne part :

  | Deux appuis sur | Ce qui arrive |
  |---|---|
  | « Annuler le dernier OK » (séries, tri terminé, album terminé) | Deux OK annulés |
  | « Annuler le dernier OK » (bravo, accueil) | L'OK annulé, puis une série s'ouvre |
  | « Voir d'autres séries » | 20 séries passées au lieu de 10 |
  | « Que trier ? » | « L'année 2025 » est choisie, et l'annulation est perdue |
  | « D'autres années » | L'année 2020 est choisie |
  | « Options » | « Vos choix et ceux proposés » s'ouvre, ou « 10 séries » est coché |
  | « Corbeille » | Une photo s'ouvre en grand |
  | Une ligne du ménage | Une photo est marquée « gardée » |
  | Une série de la liste, à l'horizontale | Une photo de plus est gardée |

  → Un seul mécanisme pour tous, points 39 à 41 compris : à la racine (`TriApp`), ignorer un appui à moins d'une seconde et
  de 48 dp du précédent si l'écran ou la série a changé entre les deux. Les téléphones Samsung ont ce réglage pour tout le
  téléphone : [« Ignorer les appuis répétés »](https://www.att.com/device-support/article/19349/samsung/galaxy-s20/).
  *Contrôle : un test qui appuie deux fois sur chaque bouton de chaque écran et compare avec un seul appui.*

- [x] **45. La recherche d'album tient compte des accents.** « noel » ne trouve pas « Noël » : « Aucun ne porte ce nom »
  (`SelectionScreen.kt:143`, mesuré).
  → Comparer sans accents (`Normalizer`, forme NFD) et mot par mot : « mamie noel » trouve « Noël chez Mamie ».

- [x] **46. Corbeille en panne : « Voir les options » n'aide pas.** Le bouton (`HomeScreen.kt:108`) ouvre le haut des options ;
  la partie « Corbeille » est environ deux écrans plus bas, et l'on n'y peut rien. Juste au-dessus du message, on lit « Les
  photos non gardées vont à la corbeille d'Immich », ce qui est alors faux (`SafetyNote` dans `TrashBlock`).
  → « Demander de l'aide » (`askHelp`, qui existe déjà), puisque la phrase dit de demander à la personne qui a installé
  Immich. Ne pas afficher `SafetyNote` pendant la panne, nulle part.

- [x] **47. Un album supprimé dans Immich fait passer à toute la photothèque sans le dire** (`TriViewModel.kt:965`). La
  personne croit encore trier « Noël 2024 ».
  → Une phrase en haut de la liste : « Cet album n'existe plus dans Immich. Voici toute la photothèque. »

- [x] **48. Albums illisibles : un bouton « Réessayer », sans un mot** (`SelectionScreen.kt:106`, mesuré).
  → « Je n'arrive pas à lire vos albums. Vérifiez la connexion. » au-dessus du bouton.

- [x] **49. « Se connecter » est gris sans dire pourquoi** (`Screens.kt:594`, mesuré). GOV.UK conseille d'[éviter les boutons
  éteints](https://design-system.service.gov.uk/components/button/) : peu lisibles, ils déroutent.
  → Toujours actif ; s'il manque quelque chose, le dire sous le champ et y placer le curseur : « Il manque le mot de passe. »

### P3

- [x] **50.** « Glissez pour passer à la série suivante » s'affiche même s'il n'y a qu'une série (`SceneScreen.kt:208`). → Une
  phrase sur deux seulement.
- [x] **51.** Ménage : le bouton dit « Mettre 12 photos à la corbeille », mais l'annulation « Annuler le dernier OK »
  (`TidyScreens.kt:147` et `198`). → « Reprendre ces 12 photos ».
- [x] **52.** Accueil : deux boutons pleins quand la question du téléphone est là (« Les mettre aussi à la corbeille du
  téléphone » et « Continuer le tri »). → Le premier en `SecondButton`.
- [x] **53.** « Que trier ? » : les lignes n'ont aucun signe qu'on peut les toucher, seule la ligne choisie a une coche. → Un
  rond vide devant chacune, comme dans les options.
- [x] **54.** « Que trier ? » propose l'année en cours et la précédente même sans photo (`SelectionScreen.kt:88`). → Ne pas
  montrer une année vide quand les nombres sont connus.
- [x] **55.** Corbeille : une photo reprise n'a qu'une coche ; « Reprise » n'est écrit que pour le lecteur d'écran. → L'écrire
  sous la photo.
- [x] **56.** Annulation perdue en changeant de sélection ou en quittant un album terminé (`select`, `TriViewModel.kt:1064`).
  → Le garder (les photos restent dans « Corbeille »), mais le dire sur l'écran de fin : « Après, l'annulation ne sera plus
  possible. »
- [x] **57.** Rien ne dit que les séries passées par « Voir d'autres séries » reviendront. → Une phrase, la première fois :
  « Les autres reviendront plus tard. »
- [x] **58.** Écrans de fin, de connexion perdue et de ménage fini : le bouton principal est au milieu, alors qu'il est en bas
  partout ailleurs. → `Framed`, comme le bravo.
- [x] **59.** Sans Immich et sans autorisation (`Screens.kt:176`), le seul bouton est « Continuer ». → Ajouter « Passer à
  Immich » et « Demander de l'aide ».
- [x] **60.** Deux échecs muets, contraires à « a touch always shows something » : le partage du rapport sans place libre
  (`share`, `MainActivity.kt`) et l'ouverture des réglages (`PhoneAccess.open`). → Une phrase à l'écran.
- [x] **61.** À l'horizontale, les confettis passent sur le titre du bravo. → Les garder au-dessus de la photo.

### Intitulés

| Texte | Aujourd'hui | Proposé | Anglais |
|---|---|---|---|
| `no_faces_title` | Visages non pris en charge | Sans Immich, les visages ne comptent pas | Without Immich, faces don't count |
| `where_immich_text` | Vos photos sont sur un serveur Immich, à la maison ou ailleurs. | Vos photos sont dans Immich, à la maison ou ailleurs. | Your photos are in Immich, at home or elsewhere. |
| `trash_off` | …est désactivée : les photos seraient perdues pour de bon. Rien n'est retiré. Activez-la dans l'administration d'Immich… | La corbeille d'Immich est éteinte. Demandez à la personne qui a installé Immich de la rallumer, ou continuez sans elle : rien ne sera retiré. | The Immich trash is turned off. Ask the person who set up Immich to turn it on, or go on without it: nothing will be removed. |
| `trial_note` | Corbeille désactivée : aucune photo n'est retirée d'Immich. | Corbeille éteinte : aucune photo n'est retirée d'Immich. | (inchangé) |
| `meetings_title` | Carnet de rencontres (fait penser à un site de rencontres) | Carnet des visiteurs | Visitors' book |
| `meetings_times` | Vu 3 fois (faux pour « Une coccinelle ») | 1 visite / 3 visites | 1 visit / 3 visits |
| `tidy_done` | Rien d'autre à ranger ici ! | Rien d'autre à nettoyer ici ! | (inchangé) |
| `series_ok`, une seule | OK pour 1 série | OK pour cette série | OK for this set |
| `options_recent` | Les plus récentes, puis celles qui ont le plus de semblables | Les plus récentes d'abord | The latest first |
| `home_goal` | Encore 13 avant 100 | (inchangé) | 13 more to reach 100 |
| `how_same` | Je vérifie que c'est la même scène | Je vérifie que c'est le même moment | I check that it is the same moment |
| `how_best_text(_phone)` | …aux autres de la même scène | …aux autres de la même série | …the others of the same set |
| `how_best_more` | (inchangé) | (inchangé) | For one set, tap… |
| Verbe du doigt | Touchez | (inchangé) | « Tap » partout, jamais « Touch » |
| Orthographe | | | « ladybug », comme « favorite » et « color » |

Deux textes à couper en phrases plus courtes : `how_doubt_text` et `ask_photos_why_immich` (plus de 20 mots par phrase).

### Décision du deuxième audit

Prise par l'utilisateur le 28 décembre 2026.

| | Question | Décision |
|---|---|---|
| E | Une série de plus de 3 photos : que montrer avant l'OK (point 42) ? | Toutes sur la carte, jusqu'à 9 ; au-delà, un bouton « Voir les 14 photos » |

### Ce qui diffère de la proposition (version 31)
- **40, 41** : aucun délai en plus sur l'OK au retour d'une série ; le mécanisme commun (`Taps`) suffit et laisse le reste répondre
  aussitôt.
- **42** : deux vignettes restent à côté de la grande photo, les autres sont dessous, trois par ligne. Elles sont plus grandes ainsi.
- **43** : une série compte comme vue quand les trois quarts de sa carte ont été à l'écran, au lieu de la moitié.
- **44** : le mécanisme couvre aussi les questions (déconnexion, corbeille…), qui ne se ferment plus en touchant à côté.
- **51** : pour une seule photo, « Reprendre 1 photo ».
- Contrôles : `TapsTest` (22 écrans, 0,3 et 0,7 s, un appui comparé à deux) et `ScreensTest`.

### Dans quel ordre
1. Points 39, 40, 41 et 44 ensemble : un seul mécanisme, un seul test.
2. Point 42, puis 43 : les cartes seront plus hautes, la phrase « Encore N séries plus bas » comptera davantage.
3. Points 45 à 49, le tableau des intitulés, puis les P3.

Ensuite, mettre à jour `docs/ergonomie.md` (ligne « Prévenir l'erreur », qui ne parle que de l'OK).

## Premier audit (fait)

Fait le 28 décembre 2026 sur `837d167` (version de développement 27 et la suivante), en lisant tout le code des écrans et tous
les textes, puis en mesurant 121 écrans : téléphone, petit téléphone, paysage, tablette, sombre, texte à 150 % et 200 %. Les
numéros de ligne sont ceux de `837d167`. Les points cochés ont été vérifiés dans les versions 29 et 30 ; le point 35 est venu après la 0.5.1.

### Ce qui est bien, à ne pas toucher
- Contrôleur d'accessibilité de Google : 8 489 contrôles sur 121 écrans, aucune erreur, aucun avertissement, aucune
  note.
- Android Lint avec **toutes** ses règles, plus les règles Compose de Slack : 30 remarques, toutes internes au code,
  aucune visible à l'écran.
- LanguageTool sur les 453 textes français : aucune faute réelle. Lisibilité de Kandel et Moles : 93 sur 100 en moyenne
  (« très facile »), 5 phrases seulement au-dessus de 20 mots.
- Une photo toujours choisie d'avance, un seul OK, des mots simples, un écran avant chaque autorisation, un seul bouton
  fort par écran presque partout, les visiteurs et les trophées.
- Les espaces simples avant « ? ! : ; » ne posent pas de problème : 0 signe en début de ligne sur 5 219 retours à la
  ligne.

### P1

- [x] **1. Un appui un peu tardif sur « Ça suffit » valide 10 séries jamais vues.** Le bravo s'en va seul après 3 s
  (`RewardScreen.kt:220`). « OK pour ces 10 séries » arrive alors exactement sous « Ça suffit pour l'instant » (796 à
  844 dp contre 788 à 844 dp). La protection ne dure que 400 ms (`LOOK`, `SeriesScreen.kt:254`). Mesuré : un appui
  450 ms après le départ du bravo valide les 10 séries. Les personnes âgées sont [43 % plus
  lentes](https://www.nngroup.com/articles/usability-for-senior-citizens/), et Apple recommande de [limiter les écrans
  qui partent seuls](https://developer.apple.com/design/human-interface-guidelines/accessibility).
  → Décidé : le bravo ne part plus seul, il attend « Continuer ». Retirer `SHOWN`, `VISITED` et
  les deux commentaires qui disent le contraire (`RewardScreen.kt:57` et `114`). Ne pas mettre « Ça suffit » à la place
  où l'OK arrive ensuite.
  *Contrôle : après une minute sans rien toucher, le bravo est toujours là et rien n'est validé.*

- [x] **2. On ne peut pas annuler juste après l'OK.** C'est là que l'on voit son erreur. « Revenir en arrière » n'est ni
  sur le bravo ni sur l'accueil après « Ça suffit » (mesuré : 0 et 0) ; il faut relancer le tri puis remonter en haut de
  la liste. Et ce nom se confond avec « Retour ».
  → « Annuler le dernier OK » : sur le bravo, sur l'accueil tant que c'est possible, et dans la série. Android fait de
  même avec [« Annuler » dans la barre du
  bas](https://developer.android.com/develop/ui/views/notifications/snackbar/action). Apple : [dire ce qui sera
  annulé](https://developer.apple.com/design/human-interface-guidelines/undo-and-redo).

- [x] **3. La flèche « ‹ » en haut à gauche change de sens.** Partout elle veut dire « retour ». Dans une série ouverte,
  même dessin et même place, elle veut dire « série précédente » (`SceneScreen.kt:113`), et aucun bouton ne ramène à la
  liste (mesuré : 0). `ic_previous` sert à quatre choses : retour (`Screens.kt:343`), série précédente, photo précédente
  (`PhotoViewer.kt:172`), « Ça suffit » (`RewardScreen.kt:95`).
  → `Header` avec le retour en haut à gauche ; « ‹ Série 2 sur 10 › » sur sa propre ligne, au-dessus de « Garder ce
  choix ». Flèche avec une tige pour le retour, chevron pour précédent et suivant.

- [x] **4. Quatre écrans sans retour visible.** Attente, connexion perdue, tri terminé, album terminé (`Screens.kt`,
  `SelectionScreen.kt`) : seul le geste d'Android en fait sortir. `docs/ergonomie.md` promet le contraire.
  → `Header` vers l'accueil sur les quatre. *Contrôle : un test qui cherche le retour sur chaque écran hors accueil.*

- [x] **5. Clé refusée : l'adresse est effacée et le message trompe.** Sur une erreur 401, `signedOut()`
  (`TriViewModel.kt:807`) vide la connexion et affiche « Immich a refusé. Réessayez dans un instant. » Réessayer ne sert
  à rien, et la personne ne connaît pas l'adresse.
  → Garder l'adresse dans le champ, et une erreur à part : « Immich ne reconnaît plus ce téléphone. Reconnectez-vous :
  votre tri est gardé. » (vérifier que c'est bien le cas).

- [x] **6. La panne de corbeille est cachée tout en bas de l'accueil.** `trashTrouble` s'affiche à 5 726 px, soit deux
  écrans et demi plus bas (`HomeScreen.kt:121`), sans bouton, et demande d'aller « dans l'administration d'Immich ».
  → Premier bloc de l'accueil, avec un bouton « Voir les options » : « La corbeille d'Immich est éteinte. Vos photos ne
  risquent rien : aucune n'est retirée. Demandez à la personne qui a installé Immich de la rallumer. »

- [x] **7. « Changer de compte » ne dit pas ce que l'on perd.** « Vos réponses seront effacées », sans titre
  (`Screens.kt`, `sign_out_text`). `forget()` (`TriViewModel.kt:1390`) efface aussi les trophées, les jours de suite, la
  liste des photos à reprendre et les choix pas encore envoyés à Immich. Seuls restent le carnet de rencontres et, avec
  Immich, les photos gardées déjà étiquetées.
  → Titre « Changer de compte ? ». Texte : « Votre progression sera effacée de ce téléphone : trophées, jours de suite,
  dernières photos à reprendre. Vos photos ne changent pas. » Si des choix attendent : « 2 choix ne sont pas encore
  envoyés à Immich : ils seront perdus. » Bouton « Effacer et changer ». En local : « Effacer et recommencer ».

- [x] **8. « Tickets et factures : la garantie est passée » est faux dans certains cas.** Deux ans, c'est la garantie
  courante ; pour de gros travaux il faut garder la facture [dix
  ans](https://www.service-public.gouv.fr/particuliers/vosdroits/F19134).
  → « Ceux de plus de deux ans. Gardez ceux des travaux et des gros achats. »

### P2

- [x] **9. Qui parle ?** « Je » désigne l'application (« Voici mon choix », « de mes choix gardés ») puis la personne
  (« Me connecter », « Utiliser mon mot de passe », « Ne plus me le demander »), et ailleurs
  « l'application » parle d'elle à la troisième personne : 51 textes sur 453 à la première personne, 13 avec
  « l'application ». C'est sans doute la cause du malentendu sur « Comment je choisis ». Apple : [ne pas changer de
  point de vue](https://developer.apple.com/design/human-interface-guidelines/writing).
  → La règle de `CLAUDE.md` est la bonne : « je » est l'application qui raconte ce qu'elle fait, jamais dans ce que l'on
  touche ni dans les options. Reste à l'appliquer aux titres de page et aux boutons où « me » et « mon » sont la personne
  (tableau plus bas).
- [x] **10. « Résultats » est un outil de testeur, à une place de choix.** Et il parle d'essai même quand la corbeille
  marche : « L'essai devient fiable vers 200 », « Vous avez assez répondu pour l'essai » (mesuré).
  → Décidé : une ligne dans les options, plus de bouton sur l'accueil ni sur la page « tri terminé ». Aucun mot d'essai
  quand la corbeille est active. Reste « Serait retirée », dans le détail d'une photo (`verdict_removed`, tableau).
- [x] **11. Accueil long** : 208 mots, 12 zones à toucher, 3 écrans de haut (6 à 200 %).
  → Décidé : ne rien changer, ni les blocs ni leur ordre. Seules les alertes remontent en haut (point 6).
- [x] **12. Rien n'indique les photos qui partent, sauf leur pâleur** (0,4 dans les séries, `SeriesScreen.kt:234` ; 0,55
  dans le ménage, `TidyScreens.kt:287`). On les juge mal, et `docs/ergonomie.md` demande un signe en plus de la couleur.
  → Petite corbeille dans le coin, comme la coche, et pâleur réduite (0,6).
- [x] **13. Les portraits sont coupés dans la liste.** Cadre presque carré et `ContentScale.Crop`
  (`SeriesScreen.kt:234`) : une photo 3:4 en hauteur perd près de 30 % en haut et en bas, donc souvent une tête. C'est
  là que l'on valide 10 séries.
  → Photo entière sur fond neutre quand elle est en hauteur, ou cadre qui suit ses proportions.
- [x] **14. L'OK porte sur 10 séries, on en voit deux.** Choix de l'utilisateur, à garder.
  → Écrire « Série 1 sur 10 » sur chaque carte (déjà dit au lecteur d'écran, `position`) et, tant que le bas n'a pas été
  vu, « Encore 8 séries plus bas » au-dessus de l'OK.
- [x] **15. « Choix serré » passe inaperçu**, en petit au bout d'une ligne, alors que c'est là que l'avis compte.
  → Pastille « À vérifier : deux photos se valent ».
- [x] **16. Pendant le tri, on ne sait plus ce que l'on trie.** Le nom de l'album ou de la période n'est pas dans la
  série (mesuré : 0), et en essai rien près de l'OK ne dit que rien n'est retiré.
  → « Album Bretagne » sous le titre ; « Essai : aucune photo n'est retirée » à la place de « 20 photos iront à la
  corbeille ».
- [x] **17. La corbeille est difficile à trouver.** « Dernières photos écartées » est le tout dernier lien de l'accueil,
  limité aux 30 dernières, sans agrandissement, et un seul appui reprend la photo (`TidyScreens.kt:294`).
  → Décidé : bouton « Corbeille » en bas de l'accueil, à la place de « Résultats », quand la corbeille est active.
  Toucher une photo l'agrandit, puis « Reprendre cette photo ». Le lien du bas disparaît. Le texte dit où sont les plus
  anciennes.
- [x] **18. Œil et œil barré pour « Les garder toutes » et « N'en garder aucune »** (`SceneScreen.kt:145` et `148`). Les
  mêmes dessins montrent et cachent le mot de passe.
  → Double coche et corbeille.
- [x] **19. « ✓ Gardée » est un état, et c'est aussi le bouton** en plein écran.
  → L'état en texte sous « Photo 2 sur 3 » ; le bouton dit l'action : « La garder » ou « Ne pas la garder ».
- [x] **20. Textes coupés à 200 %** sur un téléphone de 360 dp. L'accueil et le bravo sont corrigés (`Pair`, deux lignes
  permises, test « the new buttons are whole »). Reste « Agrandir » (série ouverte), un seul mot, donc une seule ligne.
  → Toujours à 200 %, la série ouverte ne montre presque rien des photos (77 dp sur 640 au premier passage) : faire
  défiler « Les garder toutes » et « N'en garder aucune » avec elles.
- [x] **21. Erreurs de connexion loin du champ.** Le message est sous le bloc de la corbeille.
  → `supportingText` du champ en cause. Et « Cet Immich n'autorise pas la connexion par mot de passe » ne mène nulle
  part : ajouter « Utilisez une clé d'API » avec le bouton.
- [x] **22. Premier écran sans le nom ni le but de l'application.** « Bienvenue. Où sont vos photos ? »
  → « Florilège », puis « Gardez la plus belle photo de chaque série. Les autres vont à la corbeille, d'où on peut les
  reprendre. »
- [x] **23. Autorisations.** Bouton principal hors de l'écran à 200 % sur un petit téléphone : utiliser `Framed`. Pas de
  `Header`. « Tout autoriser » n'existe qu'à partir d'Android 14 ; Android 12 et 13 écrivent « Autoriser » (à vérifier
  sur un téléphone).
- [x] **24. Sans Immich, une autorisation est demandée trop tôt.** « Mettre à la corbeille sans redemander » arrive
  avant la première photo (`TriViewModel.kt:453`). Android : [demander au moment
  utile](https://developer.android.com/training/permissions/requesting).
  → À la deuxième confirmation d'Android, quand on comprend l'intérêt.
- [x] **25. « Que trier ? »** : seulement l'été, cette année et l'an dernier ; pour Noël 2012 il faut faire défiler tous
  les mois.
  → Liste des années présentes, avec le nombre de photos ; vignette pour chaque album ; recherche au-delà de 15 albums.
- [x] **26. Options.** Titres sur tous les blocs, dans l'ordre : Tri, Corbeille, Compte, Application. Dire à quel compte
  et à quelle adresse on est connecté (mesuré : 0). Changer « Quelles photos d'abord ? » efface sans le dire les
  corrections en cours (`TriViewModel.kt:1185`) : les garder, ou n'appliquer qu'à la série suivante.

- [x] **38. Un double appui sur « Ça suffit » ramène dans le tri.** Nouveau en version 29 : « Continuer le tri » de
  l'accueil arrive exactement à la même place (728 à 784 dp contre 728 à 776). Mesuré : un second appui 300 ms après le
  premier rouvre les séries. Rien n'est perdu, l'OK étant protégé une seconde, mais on croit que l'arrêt n'a pas marché.
  → En arrivant du bravo, ignorer « Continuer le tri » pendant `LOOK`, comme les autres boutons.
  *Contrôle : deux appuis au même endroit, à 300 ms ; l'accueil est toujours là.*

### P3

- [x] 27. « Du 1 juin » et « 1 janvier » : en français, « 1er » (`SceneScreen.kt:228`, `SelectionScreen.kt:224`).
- [x] 28. « 1250 photos » dans la liste des albums, « 12 345 » ailleurs : `%1$,d` dans `selection_count`.
- [x] 29. Interrupteur de la corbeille retiré de la connexion ordinaire, où il inquiète avant d'avoir rien vu. Active
  par défaut comme aujourd'hui, réglable dans les options, et gardé sur la page de la clé d'API.
- [x] 30. Agrandir dans le ménage : 36 dp dessinés sur une photo qui réagit aussi au toucher (`TidyScreens.kt:213`).
  → 48 dp.
- [x] 31. Cinq `TextButton` sans fond, contre la règle du projet (`PermissionScreen.kt:50`, `PhoneAccess.kt:92`, `120`,
  `135`, `Screens.kt:546`).
- [x] 32. « Annuler » perdu après un redémarrage : garder au moins le dernier OK.
  Fait pour le dernier OK de la journée.
- [x] 33. « Bravo, 30 séries triées ! » reste en haut de chaque série : le bravo suffit.
- [x] 34. En-tête fixe dans la série : le retour et l'annulation disparaissent en faisant défiler.
  Fait pour le retour et le titre. « Annuler le dernier OK » défile encore : il est aussi sur le bravo et sur l'accueil.
- [x] 35. [Retour prédictif](https://developer.android.com/guide/navigation/predictive-back-gesture) : une transition
  courte entre l'accueil, la série et la photo.
  Fait au plus simple (`followsBack`) : l'écran se réduit sous le geste, puis il revient, ou le précédent prend sa place. Pas fait :
  l'écran précédent visible derrière pendant le geste, qui demanderait deux écrans vivants à la fois.
- [x] 36. « Besoin d'aide ? » dans les options, avec un message à envoyer à un proche.
- [x] 37. « Œil curieux » apparaît sans explication : « Niveau : Œil curieux ».

### Intitulés

Un mot par idée. **Garder** et **mettre à la corbeille**, jamais écarter, retirer, rattraper ni « en trop ». **Série**,
jamais lot ni scène. **Annuler** pour défaire, **Retour** pour changer de page.

| Texte | Aujourd'hui | Proposé | Anglais |
|---|---|---|---|
| `login_button` | Me connecter | Se connecter | Sign in |
| `login_with_password` | Utiliser mon mot de passe | Utiliser un mot de passe | Use a password |
| `phone_manage` | Ne plus me le demander à chaque fois | Ne plus demander à chaque fois | Stop asking each time |
| `ask_never` | Ce que je ne fais jamais | Ce qui n'arrivera jamais | What will never happen |
| `series_title` | Voici mon choix | Le choix proposé | Suggested choice |
| `series_text` | Je garde les photos marquées ✓. Touchez une série pour changer. | Les photos marquées ✓ sont gardées. Touchez une série pour changer. | Photos marked ✓ are kept. Tap a set to change it. |
| `series_renew` | D'autres photos | Voir d'autres séries | Show other sets |
| `tidy_ok` | OK pour ces photos | Mettre 11 photos à la corbeille (pluriel, avec le nombre) | Put 11 photos in the trash |
| `tidy_text` | Que voulez-vous ranger ? Rien ne part sans votre accord. | Que voulez-vous nettoyer ? Rien ne part sans votre OK. | What would you like to clean up? Nothing goes without your OK. |
| `phone_title` | Et sur ce téléphone ? | Libérer aussi ce téléphone ? | Free up this phone too? |
| `phone_text` | Les photos écartées peuvent être encore sur ce téléphone. Je peux les y mettre… | Des photos mises à la corbeille d'Immich sont peut-être encore ici. Elles peuvent aller à la corbeille du téléphone, si Immich a exactement la même. | Photos in the Immich trash may still be here. They can go to the trash of the phone, if Immich has the very same one. |
| `phone_yes`, `options_phone` | Les écarter aussi du téléphone | Les mettre aussi à la corbeille du téléphone | Put them in the phone's trash too |
| `trash_aside`, `leftovers` | vous avez écarté 131 photos / 4 photos écartées sont encore dans Immich | 131 photos non gardées pendant l'essai sont toujours dans Immich / 4 photos non gardées sont encore dans Immich | 131 photos not kept during the trial are still in Immich / 4 photos not kept are still in Immich |
| `verdict_removed` | Serait retirée | Non choisie (« Ira à la corbeille » serait faux quand la personne garde quand même la photo) | Not chosen |
| `home_agreed` | de mes choix gardés | de choix gardés tels quels | of suggestions kept as they are |
| `home_spare_label` | photos en trop, 312 Mo | photos non gardées, 312 Mo | photos not kept, 312 MB |
| `reward_size` | 85 Mo de photos en trop trouvés | 85 Mo gagnés (essai : 85 Mo à gagner) | 85 MB saved (trial: 85 MB to save) |
| `trophy_light` et suivants | 100 Mo en trop | 100 Mo gagnés | 100 MB saved |
| `trophy_first`, `reward_run` | Premier lot, 2 lots d'affilée | Premier OK, 2 OK d'affilée | First OK, 2 OKs in a row |
| `options_series` | Nombre de séries à valider d'un coup | Séries par OK | Sets per OK |
| `home_first_goal`, `reward_goal` | Premier palier : 50 | Premier objectif : 50 photos | First goal: 50 photos |
| `results_title` | L'application et vous | Vos choix et ceux proposés | Your choices and the suggestions |
| `results_safe` / `results_lost` | Séries sans photo à rattraper / Photos que vous avez rattrapées | Séries sans correction / Photos que vous avez gardées en plus | Sets with no change / Photos you kept as well |
| `finished_renew` | Chercher de nouvelles photos | Chercher à nouveau | Search again |

### Décisions du premier audit

Prises par l'utilisateur le 28 décembre 2026.

| | Question | Décision |
|---|---|---|
| A | Le bravo part-il seul ? | Non : il attend « Continuer » |
| B | Où mettre « Résultats » ? | Dans les options |
| C | Que garder sur l'accueil ? | Tout, dans le même ordre ; seules les alertes remontent |
| D | La corbeille est-elle plus visible ? | Oui : bouton « Corbeille » en bas de l'accueil, photo agrandie avant de la reprendre |

### Contrôles à ajouter aux tests
Tous dans `ScreensTest` depuis la version 30 (« no word is cut… », « what is touched never says I »).
- **Texte coupé**, que le contrôleur de Google ne voit pas : pour chaque texte, `GetTextLayoutResult`, puis échec si
  `lineCount == 1 && multiParagraph.maxIntrinsicWidth > size.width + 1.5f` ou si
  `multiParagraph.height > size.height + 1.5f`. `hasVisualOverflow` ne convient pas : il est vrai presque partout.
- **Les écrans principaux à 200 %** sur 360 × 640 dp (aujourd'hui 150 % au plus).
- **Retour présent** sur chaque écran hors accueil.
- **Le bravo reste** tant que personne ne touche (point 1).
- **Voix** : aucun « je, j', me, m', mon, ma, mes » dans les boutons, options, lignes et titres de page. Les messages
  d'attente et la page « Comment l'application choisit » peuvent dire « je ».
- **Essai** : aucun texte contenant « essai » quand la corbeille est active.
