# Ergonomie

Choix tirés des guides d'Android (Core app quality, accessibilité), d'Apple (Human Interface Guidelines) et de
Nielsen Norman Group (utilisateurs âgés).

| Principe | Dans l'application |
|---|---|
| Chaque geste a un bouton (Android, Apple) | Glisser : flèches ou petites photos. Pincer ou toucher deux fois : une action du lecteur d'écran; pas de bouton à l'écran, inutile à l'essai |
| Double appui : zoom, puis retour à la photo entière (Apple) | Plein écran |
| Prévenir l'erreur plutôt que la signaler (Nielsen) | Le deuxième d'un double appui ne compte pas si autre chose est arrivé sous le doigt (1 s et 48 dp, `Taps`) ; toutes les photos sont sur la carte, en petit (jusqu'à 15) et en grand en glissant |
| Pas d'alerte pour ce qui s'annule (Apple) | OK sans question, puis « Annuler le dernier OK », sur le bravo, dans les séries et en haut de la corbeille ; pas sur l'accueil, où il restait en permanence |
| Deux états qui ne vont pas de soi : montrer les deux (Nielsen, « State-Switch Controls ») | Plein écran : une seule bascule « Gardée / Corbeille », qui glisse d'un côté à l'autre |
| Dire où l'on est (Nielsen) | Plein écran : un trait passe entre deux séries, seulement pendant le glissement, avec une petite vibration |
| Une question par écran | Première ouverture : l'adresse, puis la seule connexion que cet Immich accepte |
| Une ou deux actions fortes par écran (Apple) | `BigButton` pour la suite, `SmallButton` pour le reste |
| Un mot ou un signe en plus de la couleur (les deux) | « ✓ Gardée » ; petite corbeille sur les photos qui partent, pâles à 0,6 |
| Texte agrandi jusqu'à 200 % (Apple) | Aucun mot coupé, vérifié à 200 % sur 360 × 640 ; ce qui prend trop de place défile avec les photos |
| Contraste d'au moins 4,5 (les deux) | Vérifié par les tests |
| Zones à toucher d'au moins 48 dp (Android) | 48 à 56 dp |
| Erreur en mots simples, près du champ (Apple, Nielsen) | Connexion : message sous le champ, avec le bouton qui en sort |
| Retour visible en haut à gauche (Apple, Android) | `Header` ou `BackButton`, sur chaque écran que l'on peut quitter. Flèche à tige : retour ; chevron : photo ou série d'à côté |
| Pas d'écran qui part seul (Apple) | Le bravo attend « Continuer ». « Ça suffit » n'est jamais à la place où arrive l'OK suivant |
| Dire où en est l'application (Nielsen) | Accueil : séries prêtes, recherche en cours, connexion perdue ; une panne de corbeille passe en premier |
| Répondre à chaque geste (Nielsen) | Après OK : écran « Bravo » avec ce qui vient d'être fait, puis la suite |
| Une panne se répare seule si possible (Nielsen) | Réseau : nouveaux essais automatiques, le tri continue avec les séries prêtes |
| Animations courtes et facultatives (Apple) | L'anneau et les confettis ; suit le réglage d'Android |
| Montrer quelque chose tout de suite (Apple) | Séries de la dernière fois, souvenir du jour |
| Retrouver son travail (Android) | Changements gardés après rotation ou fermeture |
| Vibration discrète que l'on peut couper (Apple) | Suit le réglage du téléphone |
| Lecteur d'écran | Titres, numéros des séries et des photos, annonces quand l'écran change seul |

## Essai avec une personne qui découvre (29 décembre 2026)
| Vu | Changé |
|---|---|
| « Dans Immich » ou « Seulement sur ce téléphone » : choix flou dès l'ouverture | L'adresse d'abord ; « Je n'ai pas de serveur Immich » en lien dessous |
| Sur la liste, elle glisse la grande photo pour voir les autres ; elle ne devine pas qu'il faut toucher la série | Les photos glissent dans la carte ; un bouton « Comparer les 3 photos » dit le reste |
| « Garder » ou « Ne pas garder » : état ou action ? | Une bascule où les deux mots restent visibles. Toucher n'importe où la fait glisser |
| Elle trie en plein écran sans voir qu'elle change de série | Un trait entre deux séries (un cadre autour de chacune a été essayé : pas beau) |
| « Zoomer » ne sert pas | Bouton retiré |
| « Surprise » donne plus envie | Ordre par défaut |

La bascule s'écarte d'un point des guides : chez Apple et dans Material, toucher le côté déjà choisi ne change rien. Ici tout le bouton
répond, comme un interrupteur, pour ne pas avoir à viser (demandé). Un second appui pendant le glissement ne compte pas, et rien ne part avant le OK.

## Donner envie
Personne n'aime trier. Le jeu récompense donc ce qui est fait, sans jamais punir :
- après chaque OK : un bravo, la plus belle photo gardée, les photos triées et la place gagnée, le chemin vers le palier ;
- niveaux (`levels`) à chaque palier et 29 trophées (`Trophy`), dont l'image reste une surprise ; un trophée gagné a tout l'écran (`PrizeScreen`), avant le bravo ;
- jours de suite et OK d'affilée, affichés seulement à partir de deux. Les OK sont un badge à flammes à côté du « Bravo » : en petit texte
  sous les chiffres, la personne les a pris pour un reste de mise au point (30 décembre 2026) ;
- un défi du jour, court et différent chaque jour ; relevé, il a tout l'écran, puis l'accueil dit ce qui a été fait, sans être un bouton ; un mois fini est fêté et coché dans le calendrier.

Ce que l'on ne fait pas : perte de points, série « brisée », compte à rebours, bouton d'arrêt caché, notification (sauf celle
des premières séries, une seule fois). « Revenir à l'accueil » est toujours là.

## Corbeille
- Pas d'alerte à chaque OK, puisque cela s'annule ; mais le nombre de photos qui partent est écrit juste au-dessus du bouton.
- Une vraie question seulement pour appliquer d'un coup toutes les réponses de l'essai.
- « Corbeille » est un bouton de l'accueil (décidé le 28 décembre 2026, avant c'était un lien discret). La photo s'agrandit avant
  d'être reprise : un appui de trop ne change rien.
- Ménage : les photos qui partent sont pâles, comme dans les séries ; la page entière tient à l'écran avant le OK.
- Albums : un champ de recherche rond dès qu'il y en a beaucoup. Pour montrer ses chiffres, l'album qui s'appelle « Florilège » ou « Stats »
  vient en premier.
- Vidéos et « Mois par mois » sont deux parties à part. Là où l'on revoit tout (un mois, les vidéos les plus lourdes), rien n'est pâle au
  départ : seul ce que l'on touche part, et porte la petite corbeille. Sans rien toucher, le bouton dit « Tout garder et continuer ».
- Une vidéo se lance avant de décider ; sa durée, ses dimensions et son poids sont écrits dessous. Une vidéo en double est toujours montrée
  avec celle qui reste, dans les écrans des séries : la copie seule ne se comprenait pas (remarque de la personne, 30 décembre 2026).
- La fin d'une partie du ménage est un « Bravo », comme après une série : sans lui, la personne a cru que rien ne comptait pour les trophées
  (30 décembre 2026). Il vient aussi après chaque OK (vidéos, ménage et mois), avec ce qui reste et l'accueil : sans lui, la personne avait
  l'impression de ne jamais finir.
- Vidéos à comparer : trouver une vidéo prend du temps, y répondre non. Chaque « Garder ce choix » compte donc tout de suite, à la différence des
  séries de photos, et le bouton de la page n'attend jamais plus de 30 secondes si quelque chose est trouvé. Une page entamée ne se remplit
  pas : elle a une fin, et son « Bravo » (demandé par la personne, 30 décembre 2026).
- Les détails d'un fichier sont derrière le « i » du plein écran, fermés au départ : utiles à qui compare, inutiles aux autres.
- Duel (deux photos à la fois, 0.6.3) : retiré en 0.7.0. Sur un téléphone, deux photos côte à côte sont trop petites, et le plein écran,
  où l'on glisse d'une photo à l'autre, compare mieux (remarque de la personne, 30 décembre 2026).
- Un envoi en attente se fait seul ; la personne n'a rien à relancer.

## Les mots
Un mot par idée : **garder**, **mettre à la corbeille** (jamais écarter, retirer ni « en trop »), **série** (jamais lot ni scène),
**annuler** pour défaire, **retour** pour changer de page. « Je » est l'application qui raconte, jamais ce que l'on touche.

## Pour la suite
- Photos du téléphone : pas d'alerte de l'application, Android pose déjà sa question.
- Vider la corbeille ou retirer une photo non sauvegardée : jamais sans une vraie confirmation.
