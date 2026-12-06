# Widgets de l'écran d'accueil

Nibras Mobile est fournie avec onze widgets pour l'écran d'accueil. Pour en ajouter un, appuyez longuement sur un emplacement vide de votre écran d'accueil, choisissez **Widgets**, trouvez **Nibras Mobile** et faites glisser le widget voulu à sa place. La plupart peuvent être redimensionnés.

| Widget (nom dans le sélecteur) | Affiche | Nécessite un serveur Nibras ? |
|---|---|---|
| [Notes récentes](#recent-notes) | Vos notes récentes, à lire | Non |
| [Tâches du jour](#todays-tasks) | Les tâches prioritaires du jour, avec une barre d'ajout | Non |
| [Boîte de travail](#work-inbox) | Les éléments ouverts de la boîte de travail, avec une barre d'ajout | Oui |
| [Journal du jour](#todays-journal) | Les entrées de journal du jour, avec une barre d'ajout | Non |
| [Priorité maximale](#top-priority) | Toutes les notes à votre priorité maximale | Non |
| [Tableau des tâches](#tasks-board) | Toutes les tâches de vos deux priorités les plus hautes, par département | Non |
| [Indicateurs Nibras Mobile](#nibras-mobile-kpis) | Des compteurs en un coup d'œil | En partie |
| [Plans à venir](#upcoming-plans) | Vos prochains événements planifiés | Oui |
| [Fiches en favori](#bookmarked-records) | Les fiches que vous avez étoilées | Oui |
| [Heures de prière](#prayer-times) | Date hégirienne, compte à rebours, horaires du jour | Non |
| [Compte à rebours des alarmes](#alarms-countdown) | Le temps restant avant les alarmes du jour | Non |
| [État du téléphone](#phone-status) | Les niveaux de volume | Non |

!!! tip "Touchez le titre pour actualiser"
    Un widget ne se met à jour que lorsque quelque chose le redessine. Sur la plupart des widgets, **toucher le titre** le redessine immédiatement. Sur les widgets qui affichent des données du serveur (**Indicateurs**, **Plans à venir**, **Fiches en favori**), cela récupère aussi d'abord des données fraîches depuis le serveur. Toucher ailleurs sur un widget ouvre généralement l'application.

## Taille du texte { #text-size }

Tous les widgets partagent une taille de texte, réglée dans [Paramètres](settings.md) → **Calendrier et widgets**, sous **Taille du texte des widgets** (de 10 à 28 sp, 15 par défaut, la taille qu'avait toujours le widget Notes récentes). C'est la taille du texte principal d'un widget : une note, une tâche, une ligne de liste. Titres, heures et compteurs gardent leurs proportions. Les horaires de prière et Aujourd'hui dans trois calendriers restent comme avant à 15, et grandissent ou rétrécissent à partir de là.

Pour donner une autre taille à un widget, activez-le dans la liste sous la taille principale. Il a alors son propre curseur et ne suit plus la taille principale. Désactivez-le pour qu'il la suive de nouveau.

## Notes récentes { #recent-notes }

Un fil en lecture seule de ce que vous avez écrit récemment, les plus anciennes en haut et les plus récentes en bas, comme une discussion que l'on fait défiler. Le titre indique **Notes du jour** ou **N derniers jours**.

Les notes longues sont coupées après un certain nombre de mots, avec **Lire la suite**. **Touchez une note** pour la déplier sur place, et touchez à nouveau pour la replier. C'est la seule commande ; il n'y a ni filtres ni boutons.

Configurez-le dans [Paramètres](settings.md) → **Calendrier et widgets**, sous **Widget des notes récentes** :

| Réglage | Plage | Par défaut |
|---|---|---|
| Période couverte (**aujourd’hui seulement** / **N derniers jours**) | 1 à 30 jours | 3 jours |
| **N mots, puis Lire la suite** | 10 à 200 mots | 40 |

Le widget se redessine lorsque vous touchez **Enregistrer** dans les Paramètres : une nouvelle taille s'affiche donc immédiatement.

## Tâches du jour { #todays-tasks }

Les tâches écrites **aujourd'hui** à votre **Priorité maximale** (avec un titre comme **Tâches p4 du jour**). Il se vide pendant la nuit : c'est donc la liste du travail du jour, pas une archive.

Touchez **+  Ajouter une tâche…** en haut pour en saisir une nouvelle directement depuis l'écran d'accueil. Voir [Capture rapide](capture.md#add-a-task-or-journal-entry-from-the-home-screen).

## Boîte de travail { #work-inbox }

Les éléments ouverts de la boîte de travail (l'onglet **Inbox**), les plus récents en haut, chacun précédé du jour de son arrivée, avec le nombre en haut à droite. Touchez **+  Ajouter à la boîte de travail…** pour en saisir un depuis l'écran d'accueil : il s'affiche tout de suite, précédé de ⏳ tant qu'il n'a pas atteint le serveur, et part dès qu'il y a du réseau (ou à la prochaine synchronisation). Touchez le titre pour envoyer ce qui attend et recharger la liste, ou un élément pour ouvrir l'écran **Boîte de travail**.

## Journal du jour { #todays-journal }

Le journal du jour : les entrées de la première note de journal du jour (type `J`), les plus récentes en haut, chacune précédée de son heure. Touchez **+  Écrire le journal du jour…** pour ajouter une entrée : elle est ajoutée à cette note sous un horodatage `[HH:mm]`, et la première entrée du jour crée la note. La journée se lit de haut en bas dans une seule note, comme le journal **Board** du web. Les notes de journal écrites plus tard dans l'app sont des notes à part et n'apparaissent pas ici. Comme le widget des tâches, il repart de zéro chaque jour.

## Priorité maximale { #top-priority }

Toutes les notes de votre dossier à votre **Priorité maximale** (priorité 4, sauf si vous modifiez **Priorité maximale (widgets)** dans Paramètres → **Général**), de tout type et de toute date. S'il n'y en a aucune, il indique **Aucune note de priorité 4**. Toucher le titre le redessine. Ce sont des notes de votre téléphone : aucune synchronisation n'est nécessaire.

## Tableau des tâches { #tasks-board }

Un widget fait pour remplir une page d'écran d'accueil : toutes les tâches (notes de type `T`) de vos deux priorités les plus hautes, quelle que soit leur date. Avec les réglages par défaut, ce sont p4 et p3, et le titre indique **Tâches p3–p4** avec le nombre à côté. Les tâches sont regroupées par priorité, puis par département (catégorie) ; celles qui n'en ont pas vont sous **Sans département**.

Contrairement à **Tâches du jour**, il n'a pas de barre d'ajout et ne se vide pas la nuit : c'est le tableau permanent de ce qui compte. Chaque tâche suit son propre sens d'écriture, si bien que les tâches en arabe se lisent de droite à gauche. Touchez le titre pour le redessiner, ou une tâche pour ouvrir l'application sur **Tâches**.

Configurez-le dans [Paramètres](settings.md) → **Calendrier et widgets**, sous **Widget tableau des tâches** :

| Réglage | Plage | Par défaut |
|---|---|---|
| **N colonnes** | 1 à 4 | 2 |

Les deux priorités suivent **Priorité maximale (widgets)** dans [Paramètres](settings.md) → **Général**.

## Indicateurs Nibras Mobile { #nibras-mobile-kpis }

Un petit widget de compteurs, avec un libellé abrégé à côté de chaque nombre pour tenir dans une case étroite :

| Affichage | Signification |
|---|---|
| `5 nt. auj. / 1204` | Notes écrites aujourd'hui / notes au total |
| `862 fich.` | Fichiers dans votre dossier de notes, pièces jointes comprises |
| `12 fich. auj.` | Combien de ces fichiers datent d'aujourd'hui |
| `7.7 Go libres` | Espace de stockage libre sur le téléphone, en Go |
| `9 p4` | Notes à votre priorité maximale |
| `3 plans` | Plans à venir (depuis le serveur) |

Certains nombres changent de couleur pour vous avertir : trop de notes à priorité maximale, ou trop peu de plans à venir.

## Plans à venir { #upcoming-plans }

Vos prochains événements de l'agenda Nibras, indiqués par jour et heure (**Dem. 09:00** signifie demain à 09:00). Faites défiler pour en voir davantage. Touchez le titre pour récupérer des plans frais depuis le serveur. Touchez une ligne pour ouvrir l'application.

## Fiches en favori { #bookmarked-records }

Les Plans, Objectifs et Tâches que vous avez étoilés dans les [pages serveur](server-pages.md#bookmark-the-star) de l'application (fiches en favori sur ce téléphone), dans une liste déroulante. Touchez le titre pour synchroniser et redessiner.

## Aujourd'hui en trois calendriers { #today-in-three-calendars }

La date solaire du jour (en rouge un jour férié), ses dates hégirienne et grégorienne, et les occasions du calendrier
officiel de l'Iran pour **hier**, **aujourd'hui** et **demain** — chacune en persan avec l'arabe dessous. La date
hégirienne est celle de la page des prières, avec son ajustement. Touchez-le pour ouvrir le Calendrier. 4×2.

## Heures de prière { #prayer-times }

Une large bande avec la date hégirienne, un compte à rebours jusqu'au prochain horaire et une colonne par prière que vous avez choisi d'afficher, la prochaine étant mise en évidence. Elle est en arabe et de droite à gauche, écrite assez grand pour être lue à l'autre bout d'une pièce.

Le compte à rebours n'apparaît qu'à l'approche de la prochaine prière. Le seuil correspond au réglage **Compte à rebours du widget** de la page [Heures de prière](prayer.md#reminders-and-countdown) (1 heure par défaut). Une fois l'heure arrivée, la bande compte plutôt le temps écoulé depuis (**منذ 4:12**), pendant la durée du **Minuteur « منذ »** de la page Heures de prière (30 minutes par défaut). Touchez la date pour redessiner ; touchez ailleurs pour ouvrir la page Heures de prière.

## Compte à rebours des alarmes { #alarms-countdown }

Une carte intitulée **Alarmes · N aujourd’hui** qui liste chacune des [alarmes](alarms.md) restantes du jour : son heure, le temps avant qu'elle sonne et son libellé (**07:00 · dans 2 h 15 min — Réveil**). Quand il n'en reste aucune, elle indique **Plus rien aujourd’hui**. Elle se met à jour tout seul chaque minute tant qu'elle est sur votre écran d'accueil. Touchez-la pour ouvrir la page Alarmes.

## État du téléphone { #phone-status }

Intitulé **Volumes** : vos niveaux de volume **Sonnerie**, **Notifications**, **Alarme** et **Musique**, sous forme de barres. Ils se mettent à jour lorsque le volume ou le mode de sonnerie change. Touchez le titre pour actualiser. Touchez ailleurs pour ouvrir les réglages de volume du téléphone.
