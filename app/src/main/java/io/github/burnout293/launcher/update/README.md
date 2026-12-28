# Mises à jour depuis GitHub

Ce dossier ne connaît pas l'appli où il se trouve. Pour le reprendre ailleurs :

1. Copier le dossier et changer la ligne `package` de chaque fichier.
2. L'application implémente `UpdateHost`, construit `Updates` avec son `UpdateSetup` et appelle
   `updates.start()` dans `onCreate`.
3. Manifeste : les autorisations `INTERNET`, `ACCESS_NETWORK_STATE` (exigée par Android 14 pour une tâche
   qui attend le réseau), `REQUEST_INSTALL_PACKAGES`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION` et
   `POST_NOTIFICATIONS`, le service `UpdateWork`, le récepteur `UpdateReceiver`.
   Android oublie la recherche quotidienne à chaque redémarrage, et `updates.start()` la prévoit de
   nouveau : un launcher démarre toujours. Une autre appli ajoutera `RECEIVE_BOOT_COMPLETED` et
   `setPersisted(true)`.
4. Les réglages affichent `updates.state` et appellent `choose`, `useMobile`, `checkNow` et `installNow`.
   Avant `installNow`, et quand *Automatique* est choisi, vérifier `updates.allowed`.
5. Quand Android bloque les notifications de l'appli, l'annonce arrive dans `updates.state.unsaid` :
   l'afficher, puis appeler `updates.heard()`.
6. Si une autre appli peut s'occuper des mises à jour, donner `relays` et `relayed` à `UpdateSetup` : tant que la réponse
   est vraie, rien n'est cherché, annoncé ni installé. `updates.state.relayed` le dit aux réglages, qui appellent
   `updates.askRelay()` en s'ouvrant.

Il lui faut AndroidX Core et les coroutines de Kotlin, rien d'autre.
