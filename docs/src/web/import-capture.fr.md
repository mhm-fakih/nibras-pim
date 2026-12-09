# Boîte de réception : importer depuis le téléphone et l'ordinateur

Nibras repose sur le principe **capturer maintenant, classer plus tard** : les applications mobile
et de bureau vous permettent de noter des choses rapidement — hors ligne, sous forme de notes en
texte brut — et c'est dans l'application web que ces captures deviennent de véritables
enregistrements. Voir [Capturer puis classer](../concepts/capture-then-classify.md) pour l'idée
qui sous-tend ce fonctionnement.

Il existe quatre voies d'entrée :

| Source | Comment elle arrive | Où vous la traitez |
|---|---|---|
| **Application mobile** — une note que vous *envoyez* | Directement sous forme d'enregistrement dans son module, déjà mis en favori | Dans le module lui-même (regardez sous **★ Bookmarked** (★ Favoris) ou **Recently created** (Créés récemment)) |
| **Application de bureau / dossier de notes** | Sous forme de fichiers Markdown dans le dossier de notes lu par le serveur | **Local notes** (Notes locales) et **Import notes** (Importer des notes) |
| **Outils de capture** — Telegram, favoris Firefox, vidéos en ligne | Sous forme de notes écrites dans ce même dossier de notes | **Local notes** et **Import notes** |
| **N'importe quels fichiers** | Déposés dans un dossier du serveur, nommés comme une commande | **Import files** (Importer des fichiers) |

## Depuis le téléphone { #from-the-phone }

Lorsque vous envoyez une note depuis l'application mobile, elle est créée sur le serveur comme un
enregistrement dans le module indiqué par son type (tâche, journal, plan, note, objectif, écrit ou
ressource), avec sa priorité et son département, et **mise en favori**. Rien n'est à importer :
ouvrez le module et passez-la en revue. Si le téléphone était hors ligne, il envoie sa file
d'attente au retour de la connexion. Voir [Synchronisation](../concepts/sync.md).

## Depuis les outils de capture { #from-the-capture-tools }

Trois petits outils en ligne de commande font entrer des contenus extérieurs dans le dossier de notes, sous forme de
notes ordinaires prêtes pour **Import notes** :

| Outil | Ce qu'il écrit |
|---|---|
| **Telegram** | Une note **N** par exécution, *Telegram ‹chat› export*, avec les photos, vidéos et fichiers des messages dans son dossier compagnon. |
| **Notes vocales Telegram** (`./run.sh voice`) | Pas de note : chaque note vocale du groupe Telegram *تسجيلات* va directement dans le journal du jour avec la transcription de Telegram (comme une note vocale enregistrée : nettoyée par Claude, l'audio dans le dossier Repo 1 du journal), puis est supprimée du groupe ; `--keep` la laisse, `--dry-run` ne fait qu'afficher. |
| **Favoris Firefox** | Une note **R** par exécution, *Firefox bookmarks export*, les favoris regroupés par date d'ajout. |
| **Média** (via yt-dlp) | Une note **R** par exécution : une ligne de votre main, puis pour chaque vidéo son titre, sa durée, son site et son adresse, avec la vidéo, un MP3 et les sous-titres dans le dossier compagnon. |

Leur priorité et leur département viennent des valeurs par défaut du dossier de notes ; lorsque le dossier ne définit
aucun département, les notes reçoivent le département **X**, si bien qu'elles n'arrivent jamais sans département.
Donnez-leur leur vrai département au moment du classement ou de l'import. N'oubliez pas que les notes **R** ont besoin
d'un type de ressource — voir l'astuce sous [Importer des notes](#import-notes). Les outils eux-mêmes s'installent sur
l'ordinateur qui les exécute ; voir le dossier `capture/` des sources de Nibras.

**YouTube download** (Téléchargement YouTube ; barre latérale → **Import & export**, pour les administrateurs) lance
l'outil Média depuis le web, sur le serveur, lorsque les outils de capture y sont installés. Collez un ou plusieurs
identifiants ou liens YouTube (les autres sites lus par yt-dlp marchent aussi), puis choisissez :

- **Both** (les deux : un MP4 et un MP3 de chacun), **Video** (le MP4 seul) ou **Audio** (le MP3 seul) ; **Voice
  quality** (qualité voix) rend le MP3 mono à 64 kbit/s.
- **Video size** (taille de la vidéo, sauf en Audio) : **Best** (la meilleure), ou un plafond de **1080p** à
  **144p** — la meilleure version à cette hauteur ou en dessous, sinon la plus proche au-dessus. 480p ou 360p
  suffit pour une conférence, pour une fraction de la taille (une vidéo 4K de 8 minutes : ~360 Mo en Best,
  ~18 Mo en 480p). Le choix est mémorisé dans le navigateur ; le menu indique une taille approximative par minute.
- **Subtitles** (sous-titres) activés ou non : un `.srt` dans la langue parlée, celui de l'auteur s'il existe, sinon
  les sous-titres automatiques, débarrassés de leurs lignes répétées ; **Inside the video** (dans la vidéo) les
  intègre aussi au MP4.
- Un **texte de note** facultatif ; vide, c'est le titre de la vidéo.
- **Local note** (note locale) ou **Resource** (ressource) : la destination. **Resource** importe la note terminée
  aussitôt comme ressource du **Resource type** choisi (par défaut `tlk`), les médias dans son dossier Repo 1, et le
  téléchargement affiche **Open « titre »**. Les deux choix sont mémorisés dans le navigateur.

**Download** (Télécharger) le lance en arrière-plan ; la page en montre l'avancement et le journal, et **Stop**
l'arrête. **Recent downloads** (téléchargements récents) liste les 50 derniers avec leur journal, conservés après un
redémarrage du serveur ; celui qu'un redémarrage a coupé apparaît comme *interrupted* (interrompu), et tout échec
propose **Retry** (Réessayer). Une fois terminé en note locale, le chemin de la note s'affiche avec **Import as a record** (Importer comme fiche), qui
l'importe aussitôt (une note **R** a toujours besoin de son type de ressource — passez par **Import notes** pour le
choisir). Le dossier des outils est le réglage `capture.dir` (par défaut `~/prj/nibras-pkm/capture`).

## Notes locales { #local-notes }

**Local notes** affiche le dossier de notes Markdown en texte brut qu'écrit l'application de
bureau — le même dossier que celui depuis lequel **Import notes** importe. Comme le serveur lit
lui-même ce dossier, vous pouvez le parcourir depuis n'importe quel navigateur.

- **By day** (Par jour) regroupe les notes selon leur date d'écriture ; **By subject** (Par sujet)
  les regroupe par département et par cours, à l'aide des `#tags` de chaque note.
- **Filter these notes — text, tag or course…** (Filtrer ces notes — texte, tag ou cours…) réduit
  la liste.
- Cliquez sur une note pour l'ouvrir : vous pouvez modifier le texte et l'enregistrer dans le
  fichier avec **Save** (Enregistrer), ou utiliser **File this note…** (Classer cette note) pour
  en faire un enregistrement, l'ajouter à un enregistrement ou la déplacer dans son dossier.
- **Add note** (Ajouter une note) écrit une nouvelle note dans le dossier. Choisissez un **Type**
  (N — Note, T — Task, J — Journal, R — Resource, P — Plan, G — Goal, W — Writing) et une
  **Priority** (Priorité), mettez le titre sur la première ligne, et ajoutez un tag tel que
  `#A.subject` pour la classer dans un département. Cliquez sur **Write note** (Écrire la note).
- L'icône d'actualisation (**Re-read the folder** — Relire le dossier) prend en compte les
  modifications faites ailleurs.

L'icône de bac en fin de ligne, ou **File this note…** (Classer cette note) dans une note ouverte,
propose trois façons de la classer, une par onglet :

- **New record** (Nouvel enregistrement) — un enregistrement est créé à partir de la note (sous son
  cours, s'il y en a un), les fichiers associés sont copiés dans son dossier, et la note est déplacée
  dans `imported/`.
- **Add to a record** (Ajouter à un enregistrement) — choisissez un module et cherchez
  l'enregistrement ; la note est ajoutée sous son texte (ses notes, pour un département ou un cours),
  horodatée `[date heure]` du moment où elle a été écrite. Une note **J** (journal) a un raccourci,
  **Add to the day's Diary** (Ajouter au Journal du jour) : elle va dans le journal de synthèse de ce
  jour (créé s'il n'existe pas) comme entrée `[HH:mm]`, comme le fait le téléphone. La note est ensuite
  déplacée dans `imported/` ; ses fichiers associés vont dans le dossier de l'enregistrement.
- **Into a folder** (Dans un dossier) — la note elle-même, avec son dossier associé, est déplacée
  dans le dossier du dépôt 1 d'un cours, département, ressource, tâche, objectif ou écrit, et y reste
  avec les fichiers de l'enregistrement. Le cours et le département de la note sont proposés en un
  clic. Un fichier du même nom déjà présent est conservé ; le nouveau reçoit un nom en `-2`.

Chacune retire la note du dossier ; la boîte de dialogue indique ensuite où elle est allée, et
**Open the record** (Ouvrir l'enregistrement) vous y conduit.

**Archive** (Archiver), en bas à gauche de la même boîte de dialogue, est pour une note qui n'est pas
pour maintenant mais mérite d'être gardée : elle est déplacée, avec son dossier associé, dans le
sous-dossier `archived/` et quitte la liste. **Archived** (Archivées) en haut de la page liste ces
notes, les plus récentes d'abord, chacune avec **Restore** (Restaurer) pour la faire revenir. (Pour
se débarrasser d'une note, supprimez-la.)

!!! note "Rangement nocturne"
    Chaque nuit, le serveur range le dossier de notes : une note restée vide depuis plus d'un jour est déplacée dans le
    dossier `.deleted` (la corbeille de l'application de bureau), sauf si son dossier compagnon contient des fichiers,
    et les dossiers compagnons vides sont supprimés.

!!! note "Comment les sujets sont reconnus"
    Le tag `#A.subject` d'une note est comparé au champ **Note tags** (Tags de note) de vos
    **Courses** (Cours) — d'abord le tag canonique, puis les éventuels alias. Attribuez leurs tags
    à vos cours et la vue **By subject** les nommera correctement. Voir
    [Noms de fichiers et tags](../concepts/filenames-and-tags.md).

## Importer des notes { #import-notes }

**Import notes** importe en masse les notes du dossier, carte par carte.

Le **nom de fichier** de chaque note porte ses métadonnées —
`date~TYPE~pPRIORITY~DEPT.md`, par exemple `2026_06_15-214006~N~p3~A.md` :

| Partie | Définit |
|---|---|
| date et heure | la date de création de l'enregistrement |
| `TYPE` | le module cible, par son code (`N` note, `T` tâche, …) |
| `p3` | la priorité |
| `A` | le département, par sa lettre |

La première ligne de la note devient le titre et le reste la description. Les fichiers du dossier
associé à la note sont copiés dans le dossier de l'enregistrement. Voir
[Noms de fichiers et tags](../concepts/filenames-and-tags.md) et
[Dossiers associés](../concepts/companion-folders.md).

Pour importer :

1. Vérifiez l'**Import folder** (Dossier d'import) en haut (un dossier sur le serveur ; cliquez sur
   **Save** si vous le modifiez).
2. Si vous le souhaitez, réduisez les cartes avec les filtres **Type** et **Priority**.
3. Lisez chaque carte : ses pastilles indiquent le module, la priorité, le département et l'heure
   tirés du nom de fichier. **Similar existing records** (Enregistrements existants similaires), à
   côté, affiche les enregistrements aux titres proches — cliquez sur l'un d'eux pour le vérifier
   avant d'importer un doublon.
4. Cliquez sur **Import** (Importer). La carte du nouvel enregistrement apparaît juste sous la
   note, et le fichier de la note est déplacé dans `imported/`. Ou cliquez sur **Add to / file…**
   (**Diary / add to / file…** sur une note J) pour ajouter la note à un enregistrement existant ou au
   Journal de son jour, ou la déplacer dans le dossier d'un enregistrement — voir
   [Local notes](#local-notes) plus haut ; cela ne demande ni type, ni priorité, ni département.

Une carte qui indique **Missing type, priority, department — can't import** (Type, priorité,
département manquants — import impossible) ou **unrecognized filename** (nom de fichier non
reconnu) doit d'abord voir son nom de fichier corrigé — renommez-le dans l'application de bureau,
puis rechargez la page.

!!! tip "Les notes de ressource ont besoin d'un type de ressource"
    Les notes de type **R** deviennent des ressources, et une ressource a besoin d'un type avant de
    pouvoir être classée. Choisissez un **Default resource type (for R notes)** (Type de ressource
    par défaut, pour les notes R) en haut de la page, ou cliquez sur l'une des pastilles de type
    d'une carte pour le remplacer (cliquez à nouveau pour revenir au type par défaut).

### Trouver les doublons { #finding-duplicates }

Le panneau **Find duplicates already in the database** (Trouver les doublons déjà présents dans la
base) analyse un module entier à la recherche d'enregistrements saisis deux fois. Choisissez le
**Module** et une **Method** (Méthode), puis cliquez sur **Scan** (Analyser) :

| Méthode | Ce qu'elle fait |
|---|---|
| **Fast — title match (instant)** (Rapide — correspondance de titre, instantané) | Compare les titres. |
| **Cheap AI — embeddings, same language** (IA économique — embeddings, même langue) | Compare le sens, au sein d'une même langue (environ une minute). |
| **Smart AI — any language** (IA avancée — toute langue) | Évalue les paires candidates avec un modèle de langage, d'une langue à l'autre (quelques minutes). |

Les méthodes d'IA ne sont disponibles que si le serveur dispose d'un service d'IA local ; sinon
elles sont grisées. Chaque paire trouvée affiche un score de similarité et un bouton **Merge**
(Fusionner), qui ouvre la même [boîte de dialogue de fusion](records.md#merging-duplicates) que le
glisser-déposer dans une liste.

## Importer des fichiers { #import-files }

**Import files** transforme d'un coup des fichiers et des dossiers en enregistrements. Sa partie
supérieure est [Pending sync](writings-fulltext.md#pending-sync) (Synchronisation en attente) ; la
partie inférieure, **Import files / folders by name** (Importer des fichiers / dossiers par nom),
fonctionne ainsi :

1. Placez des fichiers ou des dossiers dans un **dossier de dépôt** sur le serveur et nommez chacun
   comme une [commande par lot](batch-commands.md) — par exemple `t ?done Final report.pdf`.
2. Saisissez le **Drop folder** (Dossier de dépôt, mémorisé pour la prochaine fois) et choisissez le
   **Default module** (Module par défaut) pour les noms qui ne commencent pas par un code de module.
   **Ignore** (Ignorer) liste les noms que l'analyse saute, séparés par des virgules (par défaut
   `knotes, knotes-ai, vcn, gPodder` ; sans tenir compte de la casse) ; les éléments cachés (nom
   commençant par un point) sont toujours sautés. La liste est enregistrée en quittant le champ ou à
   l'analyse.
3. Cliquez sur **Scan / preview** (Analyser / aperçu). Chaque élément indique ce qu'il va créer
   (**Create ‹module›: “titre”**), ce qu'il va lui arriver et le dossier où il ira — ou pourquoi il ne
   peut pas être importé. Ce dossier suit la disposition réelle du module dans le dépôt 1, par type et
   par centaines d'identifiants, comme réglé dans [Settings → Modules](settings.md#modules).
4. Cliquez sur **Import** pour un seul élément, ou sur **Import all** (Tout importer).

Un **fichier** est déplacé dans le dossier repository-1 du nouvel enregistrement et renommé selon
son titre ; un **dossier** devient le dossier de l'enregistrement. Les éléments importés restent sur
la page, avec une ligne ✓ indiquant le nouvel enregistrement et l'endroit où sont allés ses fichiers,
jusqu'à la prochaine analyse.

## Traitement des fichiers { #file-processor }

**File processor** (traitement des fichiers) règle un dossier une entrée à la fois — les fichiers
que vous n'avez pas nommés comme des commandes, chacun regardé avant de devenir un enregistrement.

- **Folder to settle** (dossier à régler) vaut `~/new` au départ ; tapez un autre dossier et
  appuyez sur Entrée (il est retenu). La liste en montre un seul niveau, les dossiers d'abord ;
  cliquez un dossier pour l'ouvrir, **↑** ou le chemin pour revenir. Les entrées cachées et le
  dossier `DELETED` ne sont pas listés.
- Cliquez un fichier pour le voir : une image, un texte (Markdown, texte brut, CSV…), un PDF, ou un
  enregistrement audio ou vidéo se lit dans la page. **‹ ›** parcourent les fichiers du dossier.
- À droite, dites quel enregistrement en faire :
  - **Module** et **Title** (titre) — le titre part du nom du fichier sans son extension.
  - **Its text into** (son texte dans), pour un fichier texte — le champ qui reçoit le texte :
    **Full text** pour une ressource, **Description** sinon, ou tout autre champ long.
  - **Day** (jour) et **Goes to** (va dans) — le jour que porte le nom du fichier
    (`IMG_20261114_…`, `scan 20261114….pdf`, `2026-11-14`), sinon le jour de sa dernière
    modification, et le champ de date qui le reçoit (**Published on** pour une ressource), ou
    **Nowhere** (nulle part).
  - **Then the file** (puis le fichier) va dans le dossier du dépôt 1 du nouvel enregistrement,
    ou — une image — en devient la couverture (`cover.jpg`), ou reste où il est.
- **Create record** le crée et passe au fichier suivant ; la ligne verte mène à l'enregistrement.
  **Skip** (passer) garde le fichier pour plus tard ; **Put aside** (mettre de côté) le déplace dans
  `DELETED/` du dossier réglé — rien n'est supprimé.
- **Delete** demande d'abord, puis envoie le fichier (ou le dossier) dans la corbeille du bureau,
  d'où le gestionnaire de fichiers peut le restaurer tant qu'elle n'est pas vidée.
- **Un dossier entier en un enregistrement :** le bouton ✓ sur la ligne d'un dossier le sélectionne
  au lieu de l'ouvrir. Son contenu est listé, le titre est le nom du dossier, le jour vient de ce
  nom, et **Text from** peut prendre le texte d'un de ses fichiers texte. À la création, tout ce
  qu'il contient passe dans le dossier dépôt 1 de l'enregistrement, et le dossier vidé disparaît.

Le module, et par module les champs de texte et de date choisis, sont retenus dans ce navigateur.

## Renommeur d'images { #image-renamer }

**Image renamer** (Renommeur d'images) vous aide à ranger un dossier d'images (captures d'écran,
numérisations, photos) sur le serveur avant de les classer.

1. Saisissez le **Directory path** (Chemin du dossier, un dossier sur le serveur) et cliquez sur
   **Load** (Charger).
2. Parcourez les images et donnez à chacune un **File name** (Nom de fichier) parlant —
   l'extension est conservée pour vous. Le renommage passe à l'image suivante.

Il est conçu pour le clavier :

| Touche | Action |
|---|---|
| **←** / **h** | Image précédente |
| **→** / **l** / **Space** | Image suivante |
| **r** / **F2** / **Enter** | Modifier le nom |
| **Enter** (pendant la modification) | Renommer et passer à l'image suivante |
| **Esc** | Annuler la modification |
| **d** / **Del** | Supprimer — sans confirmation |
| **u** | Annuler la dernière suppression ou le dernier renommage |

Les images supprimées sont mises de côté plutôt que détruites, ce qui rend **u** possible.
