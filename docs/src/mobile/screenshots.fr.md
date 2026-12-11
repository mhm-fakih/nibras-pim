# Captures d'écran

L'appareil photo de la barre latérale (à côté du micro) ouvre des **sessions** de captures, la même idée que l'[enregistreur vocal](recorder.md) avec des images : démarrez une session en commençant à parcourir WhatsApp, le web ou une lecture, prenez des captures au fil de l'eau, puis terminez-la. Chaque capture est rangée dans le dossier compagnon de la note de la session (`<note>.d/`) et listée dans la note avec son heure, en image intégrée.

## L'activer (une fois)

Les captures demandent Android 11 ou plus récent et le service de captures de l'app : touchez **Ouvrir les réglages d'accessibilité**, choisissez **Nibras captures** et activez-le. Android avertit qu'un service d'accessibilité peut voir l'écran ; celui-ci ne fait que prendre les captures demandées et afficher le bouton flottant, il ne lit pas l'écran et n'envoie rien. Le bouton disparaît de la page une fois le service activé.

## Prendre des captures

- **Bouton flottant** : un viseur — quatre coins et un petit point, pour lire ce qu'il y a dessous — carré par défaut (ou rond), de 36 à 72 dp. Touchez-le pour une capture ; il se masque pour ne pas y figurer. Faites-le glisser pour le déplacer ; un appui long ouvre la page. Il s'affiche pendant une session, ou toujours si vous le choisissez.
- **Bouton d'accessibilité** (l'icône de personne en bas à droite de la barre de navigation) : masque ou affiche le bouton flottant, pour qu'il ne gêne pas la lecture et revienne d'un geste — aussi sans session ouverte. Il peut aussi prendre une capture (réglage).
- **Tuile des réglages rapides** « Capture » : ajoutez-la ; la toucher ferme le volet et prend la capture.
- **Notification de la session** : **Capture** et **Terminer la session**.

Sans session ouverte, la première capture en ouvre une (sans nom), qui reste ouverte jusqu'à ce que vous la terminiez.

## L'annotateur

Chaque capture s'ouvre dans l'annotateur d'images de l'app (stylo, surligneur, recadrage), en parcourant les autres captures de la session. Une **étiquette** saisie là est ajoutée au nom de fichier en suffixe (`2026_12_11-074103_01 facture.png`) ; le lien de la note suit. **Retour** ramène à l'app d'origine. Désactivez-le pour enchaîner les captures sans interruption ; ouvrez-les plus tard depuis la page ou la note.

## Réglages

- **Bouton flottant** : forme, taille, affichage sans session.
- **Bouton d'accessibilité** : masquer/afficher le bouton flottant, ou prendre une capture.
- **Format** : PNG (sans perte, texte net, environ 1 Mo par capture), JPEG ou WebP (80/90/100 % ; le tiers de la taille, WebP le plus petit).
- **Nom de fichier** : les jetons de l'enregistreur : `{stamp}`, `{date}`, `{time}`, `{n}` (numéro dans la session), `{session}` (son nom) ; un aperçu montre le résultat.
- **Type de note de la session** : J (journal) par défaut ; celui de l'enregistreur vocal est N.
- **Vibrer** à chaque capture.
