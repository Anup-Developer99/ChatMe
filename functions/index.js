const { onCall, HttpsError } = require('firebase-functions/v2/https');
const { defineSecret } = require('firebase-functions/params');
const admin = require('firebase-admin');

admin.initializeApp();
const ACCESS_CODE = defineSecret('CHATME_ACCESS_CODE');

exports.verifyAccessCode = onCall({ secrets: [ACCESS_CODE] }, async request => {
  if (!request.auth) throw new HttpsError('unauthenticated', 'Sign in required.');
  if (typeof request.data?.code !== 'string' || request.data.code !== ACCESS_CODE.value()) {
    throw new HttpsError('permission-denied', 'Incorrect access code.');
  }
  await admin.firestore().doc('accessGrants/' + request.auth.uid).set({
    grantedAt: admin.firestore.FieldValue.serverTimestamp()
  });
  return { ok: true };
});

exports.acceptFriendRequest = onCall(async request => {
  if (!request.auth) throw new HttpsError('unauthenticated', 'Sign in required.');
  const uid = request.auth.uid;
  const fromUid = request.data?.fromUid;
  if (typeof fromUid !== 'string' || fromUid === uid) {
    throw new HttpsError('invalid-argument', 'Invalid friend request.');
  }

  const db = admin.firestore();
  const requestRef = db.doc('users/' + uid + '/requests/' + fromUid);
  const chatId = [uid, fromUid].sort().join('_');
  const chatRef = db.doc('chats/' + chatId);

  await db.runTransaction(async transaction => {
    const snapshot = await transaction.get(requestRef);
    if (!snapshot.exists || snapshot.data().status !== 'pending' ||
        snapshot.data().fromUid !== fromUid) {
      throw new HttpsError('failed-precondition', 'Friend request is no longer pending.');
    }
    transaction.update(requestRef, { status: 'accepted' });
    transaction.set(db.doc('users/' + uid + '/friends/' + fromUid), {
      since: admin.firestore.FieldValue.serverTimestamp()
    });
    transaction.set(db.doc('users/' + fromUid + '/friends/' + uid), {
      since: admin.firestore.FieldValue.serverTimestamp()
    });
    transaction.set(chatRef, {
      members: [uid, fromUid].sort(),
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    }, { merge: true });
  });

  return { ok: true };
});
