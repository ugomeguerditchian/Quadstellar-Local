# Micrologiciel du Quadstellar à volets motorisés

La [fiche Gamer Storm](https://www.gamerstorm.com/fr/product/CASES/2017-12/1632_7473.shtml) identifie le boîtier d’origine par la référence DP-EATX-QUADSTLR. L’appellation commerciale seule ne permet pas de confirmer la révision de la carte.

## Lecture de la version

Lorsque le contrôleur répond, toucher **Connecté** en haut à droite et lire la ligne **Micrologiciel**. Quadstellar Local affiche les trois octets de version renvoyés lors de la découverte, séparés par des points. La lecture utilise la réponse déjà reçue. Aucune commande de mise à jour n’est envoyée. La valeur n’a pas encore été comparée à celle d’un boîtier réel.

## Ce que montre l’APK V1.3

Dans le paquet Android `app.gamer.quadstellar` version 26, les fichiers suivants permettent de vérifier les observations.

- `net/UdpClient.java` lit la version du contrôleur aux positions 34 à 36 en comptant à partir de zéro.
- `Config.java` distingue la mise à jour de l’application Android de la constante `VERSION_URL_7`, qui pointe sur `www.lingansmart.cn/ESP/FAN/version.txt`.
- `ui/fragment/HomeFragment.java`, dans `getUpDataUrl`, prévoit de récupérer un numéro de version puis de le transmettre au contrôleur. Ce fichier texte ne contient pas le programme de la carte. Le menu principal de la V1.3 propose la mise à jour de l’application. Je n’ai pas identifié de parcours utilisable pour mettre à jour le boîtier.

Je n’ai trouvé aucune image de micrologiciel identifiable pour cette carte dans l’APK, sur la fiche du produit ou au [centre de téléchargement DeepCool](https://fr.deepcool.com/downloadpage/). L’ancien serveur de version n’a pas répondu lors de la recherche et la [requête d’archive](https://archive.org/wayback/available?url=www.lingansmart.cn%2FESP%2FFAN%2Fversion.txt) n’a renvoyé aucune capture. Ces observations ne permettent de confirmer ni la disponibilité d’une mise à jour à distance pour cette carte ni le dernier numéro de version.

## Demande à transmettre au [support DeepCool](https://fr.deepcool.com/support/customersupport/index.shtml)

> Bonjour,
>
> Je possède le Quadstellar d’origine DP-EATX-QUADSTLR, avec volets motorisés et contrôleur Wi-Fi 2,4 GHz. La version annoncée par mon contrôleur est [à compléter si disponible].
>
> Quelle est la dernière version officielle du micrologiciel pour mon contrôleur et comment identifier la révision de ma carte ? Si une mise à jour existe, pourriez-vous me fournir le fichier officiel ou l’outil prévu pour ce modèle, la procédure de mise à jour et les consignes de récupération en cas d’interruption ?
>
> Merci pour votre aide.
