# Audit de l'expérience utilisateur

Deux audits du 28 décembre 2026, sur les versions de test 27 à 30 : 61 points, tous traités. Ce qu'ils ont changé est
dans [CHANGELOG.md](../CHANGELOG.md) (0.2.0), les principes dans [ergonomie.md](ergonomie.md). Le détail des points est dans
l'historique de ce fichier. Restent ici les décisions.

## Décisions de l'utilisateur

| | Question | Décision |
|---|---|---|
| A | Le bravo part-il seul ? | Non : il attend « Continuer ». Un appui un peu tardif sur « Ça suffit » validait 10 séries jamais vues |
| B | Où mettre « Résultats » ? | Dans les options : c'est un outil de testeur |
| C | Que garder sur l'accueil ? | Tout, dans le même ordre, même s'il est long ; seules les alertes remontent |
| D | La corbeille est-elle plus visible ? | Oui : bouton « Corbeille » en bas de l'accueil, photo agrandie avant de la reprendre |
| E | Une série de plus de 3 photos : que montrer avant l'OK ? | Toutes sur la carte, jusqu'à 9 ; au-delà, un bouton « Voir les 14 photos » |

L'OK porte sur 10 séries alors que l'on en voit deux : choix de l'utilisateur, à garder.

## Choix faits en corrigeant

- Double appui : un seul mécanisme (`Taps`), et aucun délai en plus sur l'OK au retour d'une série : le reste répond aussitôt. Il couvre
  aussi les questions (déconnexion, corbeille…), qui ne se ferment plus en touchant à côté.
- Une série compte comme vue quand les trois quarts de sa carte ont été à l'écran, et non la moitié.
- Geste de retour (point 35), au plus simple (`followsBack`) : l'écran se réduit sous le geste, puis il revient, ou le précédent prend sa
  place. L'écran précédent n'est pas visible derrière : il faudrait deux écrans vivants à la fois.
- Texte coupé, que le contrôleur de Google ne voit pas : `ScreensTest` le mesure sans `hasVisualOverflow`, vrai presque partout.
