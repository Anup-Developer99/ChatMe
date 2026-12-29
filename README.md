# ChatMe

React + Vite + Firebase real-time messaging application.

## Features
- Animated entry screen and private access-code gate.
- Server-side access-code verification through a Firebase callable Cloud Function.
- Unique usernames reserved transactionally.
- Username search and friend requests.
- Accepted-friend direct chat interface.
- Shared public community room with live Firestore listeners.

## Firebase setup
1. Create a Firebase project and register a Web App.
2. Enable Authentication > Sign-in method > Anonymous.
3. Create a Cloud Firestore database.
4. Copy .env.example to .env.local and add the Firebase Web App configuration.
5. Run npm install.
6. Install Firebase CLI, then run firebase login and firebase use YOUR_PROJECT_ID.
7. Set the private access code with firebase functions:secrets:set CHATME_ACCESS_CODE. Enter the code in the CLI prompt; do not add it to frontend files.
8. Deploy with firebase deploy --only functions,firestore:rules.
9. Run npm run dev.

## Security and production notes
- The access code is stored in Firebase Secret Manager and is not bundled into browser JavaScript.
- Firestore rules use a server-created accessGrants document; clients cannot create or modify it.
- Usernames are claimed in a Firestore transaction to prevent duplicates.
- Anonymous Auth persists in the current browser profile but does not provide cross-device account recovery. Add account linking before production.
- Enable Firebase App Check, moderation/reporting, abuse controls and appropriate retention policies before inviting the public.
- This initial release is text-only. Attachments, typing indicators, push notifications, blocking and reporting are not implemented.
