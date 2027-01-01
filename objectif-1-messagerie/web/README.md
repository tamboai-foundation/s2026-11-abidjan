# NGoma — Web (React + TModeler)

Projet de départ Foundation. Package Kotlin : `ai.tambo.foundation.ngoma`. Charte rouge (`#E0262D`, voir `tailwind.config.js`).

## Lancer l'interface
```
npm install
npm run dev
```
Build de vérification : `npm run build`.

## Écrans (de quoi réaliser le Module 1 SI)
Barre d'onglets : **Messages**, **Vidéos**, **Personnes**, **Profil**.
1. **Gestion des utilisateurs** : inscription / connexion, **Personnes** (liste, recherche, profil d'une personne, écrire un message), **Profil** (modifier son nom et sa description, voir ses vidéos, se déconnecter, supprimer son compte).
2. **Conversations et messages** : liste des conversations (recherche, filtres, épingler, sourdine, archiver), conversation (envoi, réponse, modification, suppression, réactions, pièce jointe).
3. **Publications vidéo et interactions**, façon TikTok : **Vidéos** (fil à défilement vertical, lecture de la vidéo visible), publier (photo ou vidéo, facultatives, + légende ; une légende seule est acceptée), modifier la légende, supprimer, j'aime, commentaires et réponses (aimer, modifier, supprimer les siens), publications des autres, onglet « Mes vidéos ».

## Ponts TModeler
- Interfaces : `src/lib/types.ts` (`AccountBridge`, `MessagingBridge`, `VideoBridge`).
- Les classes de démonstration restent dans `src/lib/mock.ts`, mais `src/lib/bridge.ts` instancie les trois ponts TModeler : comptes, messagerie et publications.
- Les modèles métier sont dans `core/src/commonMain/.../models/`; leurs opérations sont dans `AccountCore.kt`, `MessagingCore.kt`, `PostController.kt`, `CommentCore.kt` et `MediaCore.kt`.
- Les photos, vidéos et pièces jointes sont rangées dans IndexedDB (`src/lib/files.ts`). Dans TModeler, chaque fichier est une ligne de `Media` : `file` (`FileField`) garde son chemin, `media:` suivi d'un identifiant unique, et `type` dit si c'est une image, une vidéo, un son, un document ou un autre fichier. `Post.media` et `MessageAttachment.media` pointent vers cette ligne ; une publication et un message peuvent donc montrer le même fichier, qui n'est effacé que lorsque plus rien ne le montre (`MediaCore.kt`). Le `TFile` web de TModeler vit en mémoire et se vide au rechargement : c'est pourquoi les octets restent dans IndexedDB. Un fichier n'existe donc que dans le navigateur qui l'a reçu, tant que l'application n'a pas de serveur.

## TModeler (core Kotlin/Wasm)
- `core/` : `co.tamboai:TModeler:1.0.1` (Maven Central), `core/src/commonMain/.../NGomaCore.kt` initialise les modèles métier et expose leurs contrôleurs.
- Construire (un seul build Gradle à la fois, c'est lourd) :
```
npm run core:build
npm run sync:core
```
  Le core est copié dans `src/core` (jamais dans `public/` : Vite refuse d'y importer du code) et chargé par `src/lib/tm.ts`.
- Règles TModeler web : `TextField` / `BoolField` avec `.default(...)` ; nom de base = nom + version (`DB_VERSION` dans `NGomaCore.kt`, l'incrémenter repart d'une base vide). À incrémenter à chaque changement de modèle ; `src/lib/database.ts` efface alors les bases des versions précédentes.

## Intégration TModeler (F1-16)
Les trois modules sont reliés aux modèles TModeler via le core Kotlin/Wasm :
- **Comptes (`User`, `Session`)** : `AccountCore.kt` et `src/lib/accountBridge.ts` gèrent l'inscription, la connexion, la restauration de session et la gestion du profil dans TModeler (`DB_VERSION = 6`). L'identifiant est unique dans la base. Le mot de passe n'est jamais enregistré : `src/lib/password.ts` en calcule une empreinte (PBKDF2-SHA-256) avec un sel tiré au hasard pour chaque compte. `User` garde le sel (`passwordSalt`) et l'empreinte (`passwordHash`) ; à la connexion, on relit le sel, on recalcule l'empreinte et `AccountCore.kt` la compare. Web Crypto demande `https` ou `localhost`.
- **Messagerie (`Conversation`, `ConversationMember`, `Message`, `MessageReaction`, `MessageAttachment`, `Media`)** : `MessagingCore.kt` gère les conversations, messages, pièces jointes, réactions, compteurs de non-lus et préférences de conversation. Les modifications et suppressions de messages sont limitées à leur auteur. Une réaction est une ligne de `MessageReaction`, une seule par personne, par message et par émoji : une personne peut garder plusieurs émojis différents. Dans un groupe, un membre peut partir (`LEFT`) et un administrateur peut en ajouter ou en retirer (`REMOVED`) ; `leftAt` garde la date, et revenir crée une nouvelle ligne. La liste des membres ne montre que les actifs (`ACTIVE`) ; les anciens passages restent dans la base.
- **Publications & Likes (`Post`, `PostLike`, `Media`)** : `PostController.kt` exécute les opérations CRUD et le basculement des likes dans `TGate.data` / `TGate.main`, relié à l'écran `VideoFeed` via `src/lib/videoBridge.ts`.
- **Commentaires (`Comment`, `CommentLike`)** : `CommentCore.kt` gère les commentaires, réponses et likes associés ; la suppression d'une publication nettoie ses likes et commentaires liés.
- **Identité courante** : `src/lib/bridge.ts` expose `getCurrentUserId()` à partir de la session TModeler active au lieu de la constante mock `ME`.
