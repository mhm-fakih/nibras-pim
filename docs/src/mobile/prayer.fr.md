# Heures de prière et adhan

**Heures de prière** (l'icône de la mosquée, la première de **Sur ce téléphone**) affiche les heures de prière du jour et la date hégirienne, et peut appeler l'adhan, vous prévenir à l'avance et mettre votre téléphone en silence (ou en vibreur) pendant la prière. Tout est calculé sur le téléphone : cela fonctionne donc hors ligne, et rien concernant votre position ne quitte l'appareil.

## La page { #the-page }

- **La date hégirienne**, puis la date du jour et le nom de votre lieu.
- **La suivante** : la prochaine prière, son heure et un compte à rebours en direct (**dans 1 h 12 min**, puis **dans 4 min 30 s** à l'approche). Pendant un moment après l'arrivée d'un horaire, ce cadre affiche plutôt cette prière et compte à partir d'elle (**منذ 4:12**, « depuis 4:12 »), avec la suivante en dessous. Cette durée est le réglage **Minuteur « منذ »** sous **Adhan**.
- **Les horaires** : Fajr, Chourouq (lever du soleil), Dhohr, Asr, Maghrib et Icha, chacun avec son nom arabe. Le prochain est mis en évidence, et une icône de haut-parleur (**Adhan activé**) signale les horaires où l'adhan sera appelé. Si vous avez décalé un horaire, l'ajustement est affiché à côté.

Sous les horaires se trouve une rangée de cinq puces. Chacune ouvre un panneau de réglages en dessous ; touchez-la à nouveau pour le fermer. **Chaque modification prend effet immédiatement ; il n'y a pas de bouton Enregistrer.**

| Puce | Panneau |
|---|---|
| **Horaires** | Les horaires à afficher, et les ajustements de chacun |
| **Méthode** | Le début de l'Asr, la méthode de calcul, votre position, les règles pour le Grand Nord |
| **Adhan** | Interrupteur général, son et volumes de l'adhan, compte à rebours du widget et minuteur « منذ », rappels, bips avant le Chourouq |
| **Silence** | **Après l’adhan** : mettre le téléphone en silence, ou en vibreur, aux heures de prière |
| **Hégire** | L'ajustement de la date hégirienne |

## D'abord : définir votre position { #first-set-your-location }

Les horaires dépendent de l'endroit où vous êtes. Ouvrez **Méthode → Votre position** :

- Touchez **Utiliser ma position** pour remplir la **Latitude** et la **Longitude** à partir de la dernière position connue du téléphone. Android demande l'autorisation de localisation la première fois. Seules les coordonnées sont lues, et seulement lorsque vous appuyez sur le bouton. Rien n'est consulté en ligne.
- Ou saisissez vous-même les coordonnées.
- **Nom du lieu (affiché en haut)** n'est qu'un libellé pour l'en-tête de la page.

## Horaires { #times }

- **Horaires à afficher** : décochez ceux dont vous ne voulez pas. Les horaires masqués sont aussi exclus des rappels et du widget.
- **Ajuster chaque horaire** : ajoutez ou retirez des minutes (de −60 à +60) avec les boutons − et +, et **réinitialiser** pour revenir en arrière. C'est ainsi que vous vous alignez sur la mosquée où vous priez réellement. Aucune méthode de calcul ne concorde avec toutes les mosquées.

## Méthode { #method }

- **École — début de l’Asr** : **Standard (chaféite / jaʿfarite)** ou **Hanafite**. Les deux diffèrent d'environ une heure en été.
- **Méthode de calcul** : de combien le soleil doit être sous l'horizon pour le Fajr et l'Icha. Chaque option affiche ses angles :
    - **Ligue islamique mondiale** (par défaut)
    - **Société islamique d’Amérique du Nord**
    - **Autorité générale égyptienne d’arpentage**
    - **Umm al-Qura, La Mecque**
    - **Université des sciences islamiques, Karachi**
    - **Institut de géophysique, Téhéran**
    - **Chiite duodécimain (Institut Leva, Qom)**

    Les méthodes chiite duodécimaine et de Téhéran retardent aussi le Maghrib jusqu'à ce que le soleil soit à 4° sous l'horizon, au lieu du coucher du soleil.
- **Nuits du Grand Nord** : au-delà d'environ 48° de latitude, il existe des nuits d'été où le Fajr ou l'Icha n'ont jamais lieu. Laissez ce réglage sur **Aucune (laisser indéfini)**, sauf si un horaire apparaît vide. Sinon, choisissez **Milieu de la nuit**, **Un septième de la nuit** ou **Selon l’angle**.

## Adhan { #athan }

### Interrupteurs { #switches }

- **Alertes activées** : l'interrupteur général. Désactivé, la page affiche toujours les horaires, mais rien ne sonne et aucune alarme n'est programmée. La page avertit alors : **Les alertes sont désactivées — les horaires restent affichés, mais rien ne sonnera.**
- **Horaires de prière dans l’appli** : désactivé, il retire toute la page du rail et ne programme rien. Le même interrupteur se trouve en haut de l'onglet **Heures de prière** des [Paramètres](settings.md#prayer-times) : c'est par là que la page revient.

### L'adhan { #the-athan }

- **Appeler l’adhan à** : choisissez les prières qui ont droit à l'adhan (Dhohr et Maghrib par défaut). Le Chourouq est le lever du soleil, pas une prière : il ne figure donc jamais dans cette liste.
- **Le son** : sans fichier choisi, l'adhan joue le **son d'alarme par défaut du téléphone**. Pour entendre un véritable adhan, touchez **Choisir un fichier d’adhan** et sélectionnez le fichier audio de l'enregistrement voulu. **Effacer** revient au son d'alarme par défaut. **Écouter** le joue tout de suite au volume d'alarme actuel du téléphone ; **Arrêter** l'arrête.
- L'adhan est joué sur le canal sonore des **alarmes** : il reste donc audible lorsque le téléphone est mis en silence pour la prière.
- **Volume pour chacune** : un volume distinct par prière (80 % par défaut). Pendant l'adhan, le volume d'alarme du téléphone est réglé à ce niveau, puis remis comme avant : 25 % sonne donc pareil quel que soit le volume d'alarme laissé. 0 coupe celui-ci. Les boutons **Écouter :** jouent l'adhan de chaque prière exactement au volume qu'il utilisera.
- **Monte en N s** : l'adhan commence plus bas et monte jusqu'à son volume en ce nombre de secondes (20 par défaut ; 0 démarre au maximum). **Depuis N dB** règle de combien il commence plus bas : −10 dB par défaut (environ deux fois moins fort), jusqu'à −40 dB. La montée continue écran éteint. Android 8 et plus ; sur les téléphones plus anciens, il démarre à son volume. Les boutons **Écouter :** montent aussi.
- **Adhan N dB moins fort** : tout l'adhan moins fort de cette valeur (de 0 à −40 dB), en plus du volume de chaque prière, dans le lecteur lui-même. Pour un téléphone dont le pas d'alarme le plus bas reste fort, ou dont (Samsung) le volume par prière ne peut choisir qu'un pas d'alarme. Pour essayer un niveau vite, réglez les mêmes dB sur le [minuteur rapide](settings.md#quick-timer).

Lorsque l'adhan est joué, une notification apparaît avec un bouton **Arrêter**. Pendant la lecture, les touches de volume du téléphone montent ou baissent l'adhan (et les bips du Chourouq), même écran éteint, et une pression pause ou arrêt sur un casque l'arrête.

### Coran avant l'adhan { #quran-before-the-athan }

Une récitation tirée d'un dossier du téléphone, quelques minutes avant l'adhan des prières choisies
(**Dhuhr et Maghrib** par défaut).

- **Choisir le dossier** des récitations — des fichiers d'environ 10 minutes conviennent au départ par
  défaut, **10 min avant**. Rien n'est récité tant qu'aucun dossier n'est choisi ; l'interrupteur
  l'arrête sans oublier le dossier.
- Un fichier à chaque fois, dans l'ordre des noms, en reprenant après le dernier joué, et en
  recommençant après le dernier. La ligne sous le bouton indique le dossier, son nombre de fichiers et
  le prochain ; **Écouter** le joue tout de suite.
- Elle joue comme l'adhan de cette prière — même volume, même « plus bas de » et même montée, sur le
  flux d'alarme — avec une notification munie de **Arrêter la récitation** (l'adhan viendra quand même)
  et **Arrêter récitation + adhan** (l'adhan de cette prière reste muet aussi ; le mode silencieux et le
  reste ont lieu, et le journal l'indique). L'adhan interrompt la récitation en commençant ; un
  rappel qui tombe pendant reste silencieux plutôt que de la couper.
- Un fichier illisible (copie vide ou abîmée) est sauté au profit du suivant : un mauvais fichier ne
  donne jamais une récitation muette ; le journal en bas de la page nomme les fichiers sautés.

### Rappels et compte à rebours { #reminders-and-countdown }

- **Me rappeler avant chaque horaire** : une notification discrète peu avant chaque horaire que vous avez choisi d'afficher (**10 min avant** par défaut, réglable de 1 à 60 minutes). Activé par défaut.

### Avant le Chourouq { #beeps-before-shurooq }

Le lever du soleil met fin au temps du Fajr : il peut donc avoir son propre compte à rebours. Activez **Bips avant le Chourouq** et choisissez combien de temps avant le lever du soleil (10 min par défaut) et combien de bips (3 par défaut). Le **Volume** (80 % par défaut) leur est propre : le volume d'alarme du téléphone y est réglé pendant les bips, puis remis.

**Son du bip** : la **Tonalité intégrée** (aucun fichier requis), l'une des **Sonneries** du téléphone, ou **Un fichier**. **Écouter N** les joue tout de suite.

**Dernier rappel avant le Chourouq** (activé par défaut, 2 min avant) : une dernière notification discrète quand le temps du Fajr va finir.

### Sur le widget { #on-the-widget }

- **Compte à rebours du widget** : le [widget de prière](widgets.md#prayer-times) n'affiche son compte à rebours qu'une fois le prochain horaire aussi proche (1 heure par défaut, de 15 minutes jusqu'à **toujours affiché**).
- **Minuteur « منذ » : N min** : une fois l'horaire arrivé, la page et le widget comptent à partir de lui (**منذ 4:12**) pendant cette durée, au lieu de sauter tout de suite à l'horaire suivant, des heures plus loin (30 minutes par défaut, jusqu'à 120 ; **Minuteur « منذ » : désactivé** à 0).

## Silence { #silence }

La puce **Silence** ouvre **Après l’adhan**, avec trois choix :

| Choix | Ce qui se passe à l'heure de la prière |
|---|---|
| **Rien** (par défaut) | Rien ; la sonnerie n'est pas touchée. |
| **Silence** | La sonnerie passe en silencieux. |
| **Vibreur** | La sonnerie passe en vibreur. |

Dans les deux cas, elle est ensuite remise exactement comme avant. Avec **Silence** ou **Vibreur**, deux réglages de plus apparaissent :

- **Pendant N min** : combien de temps rester ainsi (15 par défaut, de 5 à 60).
- **À ces horaires** : les prières concernées (Dhohr et Maghrib par défaut). Ce choix est indépendant de l'adhan : vouloir le calme pendant la prière et vouloir entendre l'appel sont deux choix différents.

!!! note "Accès « Ne pas déranger »"
    Android ne permet à une application de modifier la sonnerie que si vous lui accordez l'accès « Ne pas déranger ». S'il manque, le panneau l'indique. Touchez **Autoriser l’accès** et activez Nibras Mobile dans la liste.

## Journal de l'adhan { #athan-log }

En bas de la page, chaque adhan et récitation tel qu'il s'est réellement passé : le jour et la prière,
l'heure **prévue**, l'heure de **déclenchement** et le **retard** entre les deux (en rouge dès une
minute). Le retard vient du téléphone — l'économie d'énergie retient l'alarme — c'est donc ici qu'on
voit si l'adhan est à l'heure. « sans son » signifie que l'alarme est arrivée sans rien pouvoir jouer
(un fichier déplacé, par exemple). Les 100 derniers sont gardés ; **Vider le journal** l'efface.

## Hégire { #hijri }

La date hégirienne est calculée de manière arithmétique : elle n'a donc besoin d'aucun réseau. Le mois réel commence avec l'observation du croissant de lune, ce qui peut tomber un jour plus tôt ou plus tard.

- **Décaler de** : avancez ou reculez la date d'un jour pour la faire correspondre à ce qui a été annoncé là où vous vivez.
- **Le jour commence au Maghrib** : le jour musulman commence au coucher du soleil, donc après le Maghrib, la date affichée est déjà celle du lendemain. Activé par défaut.

## Solaire (Shamsi) { #shamsi }

La puce **Solaire (Shamsi)** affiche un mois du calendrier solaire iranien, le samedi en premier et de droite à
gauche comme le calendrier iranien est imprimé. Chaque jour montre son numéro solaire, avec dessous les jours grégorien
et hégirien ; les jours fériés (officiels et vendredis) sont en rouge, et un point signale un jour avec des occasions.
Touchez un jour pour ses trois dates et les occasions du calendrier officiel de l'Iran, en persan avec l'arabe. Les
flèches changent de mois ; **امروز** revient à aujourd'hui. Les jours hégiriens suivent l'ajustement réglé sous
**Hégire** ci-dessus.

## Voir aussi { #related }

- [Alarmes liées aux prières](alarms.md#prayer) : une alarme un nombre donné de minutes avant ou après n'importe quelle prière.
- Le [widget Heures de prière](widgets.md#prayer-times) sur votre écran d'accueil.

!!! tip "Position par défaut"
    Tant que vous n'avez pas défini la vôtre, la page utilise une position par défaut. Définissez la vôtre sous **Méthode → Votre position** avant de vous fier aux horaires.
