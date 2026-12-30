# Au-delà des doublons : ce que l'on a cherché

Recherche faite le 30 décembre 2026 pour la 0.7.0 : ce qu'Immich propose, ce que ses utilisateurs demandent, ce que font les autres
applications de tri, et ce que nous en gardons. Lue sur le web, sans mesure sur une vraie photothèque.

## Ce qu'Immich propose déjà

| Dans Immich | Ce qui manque à une personne âgée |
|---|---|
| Recherche des doublons, photo par photo | Pas de choix proposé d'avance selon les yeux, le sourire et la netteté |
| [Revue des gros fichiers](https://github.com/immich-app/immich/discussions/17437), dans les outils de la page web | Dans le navigateur ; elle ne dit pas quelle vidéo est la copie d'une autre |
| Libérer de la place sur le téléphone | Ne touche qu'aux copies locales, pas au serveur ni aux sauvegardes |

Les notes de la version 4.0 ne disent rien de nouveau sur les doublons ni les vidéos.

## Ce que les gens demandent

| Demande | Chez nous |
|---|---|
| [Garder ou jeter une photo après l'autre](https://github.com/immich-app/immich/discussions/24332), [d'un geste](https://github.com/immich-app/immich/discussions/24059) | « Mois par mois » : toute la page se voit, on touche ce qui part |
| [Trier par scène](https://github.com/immich-app/immich/discussions/32805) | Fait dès la première version : les séries |
| [Nettoyer les captures d'écran et les publicités](https://github.com/immich-app/immich/discussions/23995) | Fait : « Ménage » |
| Trouver ce qui prend de la place | « Les vidéos les plus lourdes » |
| Enlever les vidéos envoyées par messagerie, déjà là en mieux | « Vidéos en double » |

## Ce que font les applications qui donnent envie

Swipewipe, Space Swipe et les autres ont trois points communs : **un mois à la fois**, le plus lourd d'abord, et un retour en
arrière toujours visible. Nous les reprenons. Nous laissons le reste : abonnement, publicité, notification, série de jours « perdue ».

Le geste « à gauche on jette, à droite on garde » n'est pas repris. Il demande une décision par photo ; ici, tout reste sans rien
faire. Et glisser sert déjà à passer d'une photo à l'autre : le même geste ne peut pas aussi jeter.

## Ce que la 0.7.0 en fait

- **Vidéos**, une partie à part : doubles, très proches, très courtes, enregistrements d'écran, reçues par message, les plus lourdes.
- **Mois par mois**, une autre partie : tout reste, sauf ce que l'on touche. Un mois fini est marqué, et fêté.
- **Le défi du jour** : une seule petite chose, qui change chaque jour, sans pénalité ni notification.

Le tri des séries ne change pas. Ce que l'on garde dans « Mois par mois » ou parmi les vidéos les plus lourdes ne reçoit pas l'étiquette
« Florilège » : ces photos restent proposées dans les séries.

## Ce que l'on ne fait pas, et pourquoi

| Idée | Raison |
|---|---|
| Vidéos « ratées » : noires, dans la poche | Il faudrait lire la vidéo. La vignette seule tromperait : une vidéo peut commencer dans le noir |
| Noter les photos seules et proposer les moins belles | Une photo ratée peut être la seule d'une personne. Rien ne la remplace |
| Compresser les vidéos | Change l'original, et Immich ne le propose pas : ce serait une autre application |
| Classement permanent, jours perdus | Fait honte ou presse ; les scores de la famille ne nomment jamais le dernier, et on peut s'en retirer |

## À mesurer sur une vraie photothèque

- Part des vidéos en double qui n'en sont pas. La 0.7.2 en montrait ; depuis, des images des deux vidéos sont comparées ([moteur.md](moteur.md)).
- Temps et données que prend cette comparaison, en Wi-Fi et en 4G.
- Part des vidéos très courtes que la personne garde.
- Lecture d'une vidéo 4K lourde en Wi-Fi et en 4G.
- Suites possibles : photo du mois, album de l'année, vidéos du téléphone sans Immich.
