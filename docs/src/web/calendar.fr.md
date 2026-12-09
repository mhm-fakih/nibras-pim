# Calendrier

Nibras propose deux calendriers : le petit, dans la barre latérale de chaque module, pour accéder
rapidement à un jour, et la page complète **Calendar** (Calendrier), pour planifier votre semaine.

## Le mini-calendrier { #the-mini-calendar }

Dans toute vue de module, la barre latérale affiche un calendrier compact sous le nom de l'application.

- Par défaut, il affiche **Last 2 weeks** (2 dernières semaines : la semaine dernière et celle-ci,
  en commençant le lundi). Cliquez sur la flèche de dépliage pour voir **the full month** (le mois
  entier) avec les numéros de semaine ISO ; votre choix est mémorisé.
- Un petit **point** sous une date signifie que des fiches du module courant ont été créées ce jour-là.
- Une date en **gras** possède une entrée de journal.
- Le jour courant est entouré.

**Cliquer sur une date** ouvre le **journal récapitulatif** de ce jour dans le module Journal — et le
crée s'il n'existe pas encore, de sorte qu'il y en a toujours exactement un par jour pour écrire. Si
le module Journal est désactivé, cliquer sur une date ne crée rien ; le volet central liste alors
toutes les fiches de ce jour dans vos modules activés.

!!! tip "Astuce"
    Pour filtrer la liste courante sur un seul jour sans ouvrir de journal, utilisez plutôt le
    filtre **On day** (Le jour) en haut de la liste.

## La page Calendrier { #the-calendar-page }

Ouvrez **Calendar** depuis la barre latérale (ou appuyez sur **g c**). Elle affiche une semaine (ou un
jour) d'entrées **Journal** et **Planner** (Planificateur), ainsi que vos **sprints**, sur une grille
horaire. Un journal daté sans heure (00:00 pile et sans fin, comme le journal quotidien **Web** du
navigateur) n'a pas d'heure où se placer et n'est pas affiché.

### Se déplacer { #moving-around }

- **‹** et **›** reculent ou avancent d'une semaine (ou d'un jour) ; **Today** (Aujourd'hui) y revient.
- L'en-tête affiche la plage de dates et le numéro de **semaine ISO**.
- Le calendrier mensuel à droite permet d'aller à n'importe quelle date.
- Une ligne rouge indique l'heure actuelle. Lorsque l'heure est en dehors des heures affichées, la
  ligne attend, en pointillés et accompagnée de l'heure, sur le bord supérieur ou inférieur.

### Ajuster l'affichage { #adjusting-the-view }

| Contrôle | Choix |
|---|---|
| **Week** (Semaine) / **Day** (Jour) | Sept jours à partir du lundi, ou un seul jour |
| **Slot** (Créneau) | 15, 30 ou 60 minutes par ligne |
| **From** (De) / **To** (À) | La première et la dernière heure affichées (par défaut 07:00–21:00) |

Ces réglages sont mémorisés par votre navigateur.

### Apparence des entrées { #how-entries-look }

Chaque entrée est colorée selon son **type** (les couleurs se définissent sur la page
[Parameters](administration.md#parameters)). La bordure distingue les modules : les entrées du
**planificateur** ont une bordure en tirets, celles du **journal** une bordure pleine, et les
**sprints** une bordure double. Survolez une entrée pour voir son heure et sa description ; les plans
récurrents sont marqués **⟳**.

### Ajouter une entrée { #adding-an-entry }

1. Cliquez sur un créneau — ou appuyez et faites glisser vers le bas sur plusieurs créneaux pour
   choisir une plage horaire. Pour en ajouter une qui chevauche une entrée existante, cliquez ou
   faites glisser dans la bande libre à côté (les entrées laissent une marge à gauche et à droite de
   la colonne du jour).
2. Dans **New calendar entry** (Nouvelle entrée de calendrier), choisissez le **Module** (**Planner**
   ou **Journal**). Le **Type** est réglé sur le type par défaut de ce module à chaque nouveau
   formulaire ; vous pouvez le changer — la légende dessous rappelle toujours le type par défaut,
   pour y revenir. Le dernier module utilisé est mémorisé.
3. Saisissez un **Summary** (Résumé) et une **Description** facultative ; ajustez **Start** (Début)
   et **End** (Fin) si nécessaire.
4. Facultativement, utilisez **Link to goal** (Lier à un objectif) ou **Link to task** (Lier à une
   tâche) (ceux qui sont mis en favori sont proposés).
5. Cliquez sur **Create** (Créer).

Les entrées créées ici sont automatiquement mises en favori.

### Modifier une entrée { #changing-an-entry }

- **Cliquez** sur une entrée pour l'ouvrir dans la page de lecture dans un nouvel onglet (un sprint
  ouvre la page [Sprints](tasks-kanban-sprints.md#sprints)). Utilisez-y **Edit** (Modifier) pour la
  changer.
- **Faites glisser le bord supérieur ou inférieur** d'une entrée pour changer son heure de début ou
  de fin.

Les utilisateurs en lecture seule peuvent consulter, mais pas ajouter, redimensionner ni supprimer.

## Le fil du jour { #the-day-feed }

**Fil** (à côté de Semaine et Jour) liste tout ce qui a été ajouté un jour donné, dans tous les
modules, dans l'ordre d'ajout : sous chaque heure, les fiches avec leur heure, l'icône de leur module,
leur titre et leur première ligne — la journée se lit comme « à 21 h trois ressources, puis une note ».

- Les fiches d'un même module ajoutées à la suite sont regroupées (« 3 ressources ») ; une longue
  série (un import, par exemple) montre les six premières et **Tout afficher**.
- Les puces en haut comptent les fiches du jour par module ; un clic masque ou montre ce module.
  Le choix est mémorisé.
- Les flèches à côté de la date sautent au **jour le plus proche, avant ou après, qui a des fiches**,
  en passant les jours vides ; le mini-calendrier à droite choisit n'importe quel jour.
- Un titre ouvre la fiche dans son module ; la petite flèche à côté l'ouvre en lecture dans un nouvel
  onglet. « edited » signale une fiche modifiée après son ajout (survolez pour la date).
- Les fiches comptent selon leur date d'**ajout**, pas leur date de début ou d'échéance.

## Le journal intime { #the-diary }

**Diary** (sous Views dans la barre latérale) sert à écrire le résumé de chaque jour, comme une page
d'une application de notes : les jours du mois à gauche, la page du jour à droite.

- Cliquez sur un jour et écrivez. La page est la description du journal résumé de ce jour (type
  *smm*, celui qu'ouvre le mini-calendrier). Elle est enregistrée au fil de la frappe, Ctrl+S
  enregistre aussitôt, et quitter le jour enregistre le reste ; en haut à droite : **Saved**,
  **Saving…** ou **Unsaved**.
- Un jour sans texte n'a pas de journal : il est créé au premier mot (avec son dossier du dépôt 1,
  comme depuis le mini-calendrier), si bien qu'ouvrir un jour ne laisse rien derrière soi.
- Chaque jour montre la première ligne de sa page et son nombre de mots. Les flèches changent de
  mois, **Today** revient à aujourd'hui, et Alt+↑ / Alt+↓ passent au jour suivant ou précédent.
- Les lignes en arabe et en persan vont de droite à gauche, chacune selon ses propres mots.
- Si la page a été modifiée ailleurs (un autre onglet, le formulaire Journal) depuis son ouverture,
  elle n'est pas écrasée : **Changed elsewhere** s'affiche, et **Reload** charge la page enregistrée
  à la place de la vôtre.

## Plans récurrents { #repeating-plans }

Une entrée du planificateur dont l'interrupteur **Repeats** (Se répète) est activé est une *série* :
le calendrier dessine chaque occurrence à la même heure de la journée sans les enregistrer une à une.
Une occurrence ne devient une fiche à part entière que lorsque vous l'ouvrez, la déplacez ou
l'annotez — ainsi, une année d'habitude quotidienne ne coûte rien tant que vous n'y touchez pas.

Pour supprimer une seule occurrence, survolez-la et cliquez sur le **×** dans son coin (**Remove just
this occurrence** — Supprimer uniquement cette occurrence). Pour modifier ou terminer toute la série,
modifiez la fiche d'origine du planificateur — voir
[Tâches et plans récurrents](records.md#repeating-tasks-and-plans).

## Dates solaires (Shamsi) et hégiriennes, et occasions officielles de l'Iran { #shamsi-and-hijri-dates }

Avec **Shamsi · Hijri** activé (dans la barre d'outils, activé par défaut), l'en-tête de chaque jour affiche sa date
solaire (en persan) et sa date hégirienne (en arabe) sous le numéro du jour, puis les occasions du jour selon le
calendrier officiel de l'Iran : chacune dans le persan d'origine, avec sa traduction arabe dessous. Le numéro et les
occasions d'un jour férié sont en rouge. Survolez une occasion pour en lire le texte entier.

La date hégirienne est calculée comme sur la page des prières du téléphone (avec l'ajustement `calendar.hijri-offset`
du serveur). Le calendrier officiel fixe certaines dates hégiriennes par l'observation de la lune, un jour avant ou
après le calcul ; un tel jour est marqué d'un `*`, et son infobulle donne la date hégirienne officielle. Les occasions
sont toujours au jour où le calendrier officiel les place.

Le calendrier officiel est chargé pour 1405 et 1406 (du 21 mars 2026 au 19 mars 2028), à partir des PDF de
l'Université de Téhéran ; une année suivante s'ajoute depuis son PDF avec `tools/iran-calendar`.

## Calendriers ailleurs { #calendars-elsewhere }

- Un [tableau de bord](dashboards.md) peut inclure une région **Calendar (filtered by type)**
  (Calendrier filtré par type) — par exemple uniquement les événements « famille » — à afficher sur
  un écran inutilisé.
- Les entrées du planificateur dont la date de fin est passée, ou proche, apparaissent dans les
  rapports **Overdue** (En retard) et **Due soon (7d)** (Échéance proche, 7 j) du module Planner, et
  dans les [notifications du bureau](settings.md#notifications) si vous les activez.
