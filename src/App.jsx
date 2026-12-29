import { useEffect, useState } from 'react';
import { httpsCallable } from 'firebase/functions';
import {
  addDoc, collection, doc, getDoc, getDocs, onSnapshot, orderBy, query,
  runTransaction, serverTimestamp, setDoc, where, limit
} from 'firebase/firestore';
import { ensureAuth, auth, db, functions, configured } from './firebase';
import {
  MessageCircle, Users, Globe2, Search, Send, LogOut, UserPlus, Check, Zap
} from 'lucide-react';

const norm = value => value.trim().replace(/^@/, '').toLowerCase();
const room = (a, b) => [a, b].sort().join('_');

export default function App() {
  const [stage, setStage] = useState('welcome');
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [me, setMe] = useState(null);
  const [profile, setProfile] = useState(null);
  const [tab, setTab] = useState('community');
  const [target, setTarget] = useState(null);
  const [term, setTerm] = useState('');
  const [found, setFound] = useState([]);
  const [requests, setRequests] = useState([]);
  const [friends, setFriends] = useState([]);
  const [msgs, setMsgs] = useState([]);
  const [community, setCommunity] = useState([]);
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    if (!configured) return;
    return auth.onAuthStateChanged(async user => {
      if (!user) return;
      setMe(user);
      const snapshot = await getDoc(doc(db, 'users', user.uid));
      if (snapshot.exists()) {
        setProfile(snapshot.data());
        setStage('app');
      }
    });
  }, []);

  useEffect(() => {
    if (!me || !profile) return;
    const stopRequests = onSnapshot(
      query(collection(db, 'users', me.uid, 'requests'), where('status', '==', 'pending')),
      snapshot => setRequests(snapshot.docs.map(item => ({ id: item.id, ...item.data() })))
    );
    const stopFriends = onSnapshot(collection(db, 'users', me.uid, 'friends'), async snapshot => {
      const items = await Promise.all(snapshot.docs.map(async item => {
        const user = await getDoc(doc(db, 'users', item.id));
        return user.exists() ? { uid: item.id, ...user.data() } : null;
      }));
      setFriends(items.filter(Boolean));
    });
    const stopCommunity = onSnapshot(
      query(collection(db, 'communityMessages'), orderBy('createdAt', 'asc'), limit(150)),
      snapshot => setCommunity(snapshot.docs.map(item => ({ id: item.id, ...item.data() })))
    );
    return () => { stopRequests(); stopFriends(); stopCommunity(); };
  }, [me, profile]);

  useEffect(() => {
    if (!me || !target) { setMsgs([]); return; }
    return onSnapshot(
      query(collection(db, 'chats', room(me.uid, target.uid), 'messages'), orderBy('createdAt', 'asc'), limit(200)),
      snapshot => setMsgs(snapshot.docs.map(item => ({ id: item.id, ...item.data() })))
    );
  }, [me, target]);

  async function unlock() {
    setBusy(true);
    try {
      const user = await ensureAuth();
      await httpsCallable(functions, 'verifyAccessCode')({ code });
      setMe(user);
      setCode('');
      setStage('username');
    } catch (error) {
      setNotice(error.message || 'Could not verify access.');
    } finally {
      setBusy(false);
    }
  }

  async function register() {
    const username = norm(name);
    if (!/^[a-z0-9_]{3,20}$/.test(username)) {
      setNotice('Username must be 3–20 letters, numbers or underscores.');
      return;
    }
    setBusy(true);
    try {
      const user = me || await ensureAuth();
      await runTransaction(db, async transaction => {
        const userRef = doc(db, 'users', user.uid);
        const usernameRef = doc(db, 'usernames', username);
        const existingUser = await transaction.get(userRef);
        const existingName = await transaction.get(usernameRef);
        if (existingUser.exists()) throw new Error('This account is already registered.');
        if (existingName.exists()) throw new Error('That username is already taken.');
        transaction.set(usernameRef, { uid: user.uid });
        transaction.set(userRef, {
          uid: user.uid, username, usernameLower: username, createdAt: serverTimestamp()
        });
      });
      setProfile((await getDoc(doc(db, 'users', user.uid))).data());
      setStage('app');
    } catch (error) {
      setNotice(error.message || 'Could not create account.');
    } finally {
      setBusy(false);
    }
  }

  async function searchUsers(value) {
    setTerm(value);
    const username = norm(value);
    if (username.length < 2 || !me) { setFound([]); return; }
    try {
      const snapshot = await getDocs(query(
        collection(db, 'users'),
        where('usernameLower', '>=', username),
        where('usernameLower', '<=', username + '\uf8ff'),
        limit(12)
      ));
      setFound(snapshot.docs
        .filter(item => item.id !== me.uid)
        .map(item => ({ uid: item.id, ...item.data() })));
    } catch (error) {
      setNotice(error.message || 'Search failed.');
    }
  }

  async function sendRequest(user) {
    try {
      await setDoc(doc(db, 'users', user.uid, 'requests', me.uid), {
        fromUid: me.uid, fromUsername: profile.username,
        status: 'pending', createdAt: serverTimestamp()
      });
      setNotice('Friend request sent.');
    } catch (error) {
      setNotice(error.message || 'Could not send request.');
    }
  }

  async function acceptRequest(request) {
    try {
      await httpsCallable(functions, 'acceptFriendRequest')({ fromUid: request.id });
      setNotice('Friend request accepted.');
    } catch (error) {
      setNotice(error.message || 'Could not accept request.');
    }
  }

  async function sendMessage(event) {
    event?.preventDefault();
    const text = draft.trim();
    if (!text || !me || !profile) return;
    setDraft('');
    try {
      if (target) {
        await addDoc(collection(db, 'chats', room(me.uid, target.uid), 'messages'), {
          text, senderId: me.uid, senderName: profile.username, createdAt: serverTimestamp()
        });
      } else {
        await addDoc(collection(db, 'communityMessages'), {
          text, senderId: me.uid, senderName: profile.username, createdAt: serverTimestamp()
        });
      }
    } catch (error) {
      setDraft(text);
      setNotice(error.message || 'Message could not be sent.');
    }
  }

  if (!configured) {
    return <main className="gate"><h1>ChatMe</h1><p>Configure Firebase settings in .env.local to connect.</p></main>;
  }

  return (
    <main className="shell">
      {stage !== 'app' ? (
        <section className="gate">
          <div className="logo"><MessageCircle /></div>
          <small>PRIVATE REAL-TIME NETWORK</small>
          <h1>{stage === 'welcome' ? 'Conversations' : 'Your next'}<br />
            <em>{stage === 'welcome' ? 'without limits.' : stage === 'password' ? 'step.' : 'identity.'}</em>
          </h1>
          <p>{stage === 'welcome' ? 'A place to find your people and talk in real time.' :
            stage === 'password' ? 'Enter the private access code to continue.' :
            'Choose a unique username to get started.'}</p>
          {stage === 'welcome' ? (
            <button className="enter" onClick={() => setStage('password')}>ENTER CHATME <Zap /></button>
          ) : (
            <form onSubmit={event => { event.preventDefault(); stage === 'password' ? unlock() : register(); }}>
              <input autoFocus type={stage === 'password' ? 'password' : 'text'}
                value={stage === 'password' ? code : name}
                onChange={event => stage === 'password' ? setCode(event.target.value) : setName(event.target.value)}
                placeholder={stage === 'password' ? 'Access password' : 'Your username'} autoComplete="off" />
              <button className="enter" disabled={busy}>
                {busy ? 'PLEASE WAIT…' : stage === 'password' ? 'UNLOCK CHATME' : 'CREATE ACCOUNT'} <Zap />
              </button>
              <button type="button" className="back"
                onClick={() => setStage(stage === 'password' ? 'welcome' : 'password')}>Back</button>
            </form>
          )}
          <footer>SECURE ACCESS · LIVE COMMUNITY · DIRECT CHAT</footer>
        </section>
      ) : (
        <div className="layout">
          <aside>
            <h2><MessageCircle /> ChatMe <i>LIVE</i></h2>
            <div className="me"><b>@{profile?.username}</b>
              <button onClick={() => auth.signOut().then(() => {
                setProfile(null); setMe(null); setTarget(null); setStage('welcome');
              })}><LogOut size={16} /></button>
            </div>
            <button className={tab === 'community' ? 'selected' : ''} onClick={() => { setTab('community'); setTarget(null); }}>
              <Globe2 /> Community
            </button>
            <button className={tab === 'friends' ? 'selected' : ''} onClick={() => { setTab('friends'); setTarget(null); }}>
              <Users /> Friends ({friends.length})
            </button>
            <button className={tab === 'search' ? 'selected' : ''} onClick={() => { setTab('search'); setTarget(null); }}>
              <Search /> Find people
            </button>
            <h4>FRIEND REQUESTS ({requests.length})</h4>
            {requests.map(request => (
              <div className="request" key={request.id}>@{request.fromUsername}
                <button onClick={() => acceptRequest(request)} aria-label="Accept friend request"><Check size={15} /></button>
              </div>
            ))}
          </aside>
          <section className="panel">
            <header>
              <div><small>{target ? 'DIRECT MESSAGE' : 'OPEN COMMUNITY'}</small>
                <h2>{target ? '@' + target.username : 'Community'}</h2>
              </div>
              <span>● LIVE</span>
            </header>
            {tab === 'search' && !target ? (
              <div className="directory"><h2>Find people</h2>
                <input value={term} onChange={event => searchUsers(event.target.value)} placeholder="Search username…" />
                {found.map(user => (
                  <div className="person" key={user.uid}>@{user.username}
                    <button onClick={() => sendRequest(user)}><UserPlus size={15} /> Add</button>
                  </div>
                ))}
              </div>
            ) : tab === 'friends' && !target ? (
              <div className="directory"><h2>Your friends</h2>
                {friends.map(user => (
                  <button className="person" key={user.uid} onClick={() => { setTarget(user); setTab('chat'); }}>
                    @{user.username} — Open chat
                  </button>
                ))}
              </div>
            ) : (
              <>
                <div className="messages">
                  {(target ? msgs : community).map(message => (
                    <article className={message.senderId === me.uid ? 'mine' : ''} key={message.id}>
                      <small>{message.senderId === me.uid ? 'You' : '@' + message.senderName}</small>
                      <div>{message.text}</div>
                    </article>
                  ))}
                </div>
                <form className="composer" onSubmit={sendMessage}>
                  <input value={draft} onChange={event => setDraft(event.target.value)}
                    placeholder={target ? 'Message your friend…' : 'Message everyone…'} maxLength={2000} />
                  <button disabled={!draft.trim()} aria-label="Send message"><Send /></button>
                </form>
              </>
            )}
          </section>
        </div>
      )}
      {notice && <button className="notice" onClick={() => setNotice('')}>{notice} ×</button>}
    </main>
  );
}
