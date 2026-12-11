# Enregistreur vocal

Le micro dans la barre, sous le lecteur, ouvre un enregistreur fait pour beaucoup de notes courtes : en conduisant, en réunion, en marchant.

## Sessions

- **Démarrer une session** au début du trajet (un nom facultatif, ou **Conduite**, **Réunion**, **Marche**). Elle crée une note dans votre dossier de notes.
- **Enregistrer** / **Arrêter** : le grand bouton. Chaque enregistrement est rangé dans le dossier compagnon de la note (`<note>.d/`) et listé dans la note avec son heure, un lien vers le fichier et sa durée.
- **Pause** / **Reprendre** mettent un enregistrement en pause sans créer de nouveau fichier.
- **Terminer la session** ajoute une ligne de fin (heure, nombre d'enregistrements, durée totale). Une session sans enregistrement ne laisse pas de note, sauf si vous y avez écrit.
- **Enregistrer** sans session ouverte crée un enregistrement dans sa propre note.

La notification porte les mêmes boutons, aussi sur l'écran verrouillé, et une courte vibration confirme chaque début et fin : inutile de regarder.

## Sessions continues

**Démarrer une session continue** quand quelque chose pourrait valoir d'être enregistré, sans doute pas. Elle enregistre tout le temps, en fichiers de 30 minutes par défaut. À la fin :

- **Garder et terminer** : comme toute session.
- **Effacer** : les enregistrements sont sortis du dossier de notes vers `Recordings/Nibras cleared/` et mis à la corbeille d'Android ; la note part aussi, sauf si vous y avez écrit.

## Réglages

- **Format** : M4A (AAC ; lisible partout), Opus (Ogg ; meilleure qualité pour la taille, Android 10+), AMR-WB (le plus petit).
- **Qualité** : quatre niveaux pensés pour la voix, avec le débit et la taille par heure.
- **Micro** : Standard, **Voix, bruit réduit** (par défaut : il égalise le niveau, et convient en voiture), Dictée, Brut.
- **Nom du fichier** : un modèle avec `{stamp}`, `{date}`, `{time}`, `{n}` (numéro dans la session), `{session}` (son nom), avec un aperçu.
- **Type de la note de session** (N par défaut), la longueur des fichiers d'une session continue, et la vibration.

### Que choisir

| Enregistrement | Format | Qualité | Micro |
|---|---|---|---|
| Notes vocales, en voiture | Opus | Standard | Voix, bruit réduit |
| Cours | Opus | Haute | Standard (Dictée si l’orateur est proche) |
| Conversation, réunion | Opus | Haute | Standard |

Opus donne les plus petits fichiers pour la même clarté (environ 18 Mo par heure en Haute). Ne prenez M4A que si les fichiers doivent se lire sur un iPhone ou un ancien lecteur. La réduction du bruit est réglée pour la voix la plus proche du téléphone : elle peut atténuer les personnes plus éloignées. Haute aide aussi une transcription ultérieure.
