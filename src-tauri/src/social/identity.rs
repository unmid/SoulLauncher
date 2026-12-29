//! Who is who. A player's public card is only believed when Mojang itself says
//! that the key it is signed with belongs to that Minecraft account:
//!
//!   Mojang  --signs-->  the player's certificate key  --signs-->  the card
//!
//! The card also names the EOS user that may show it, so copying somebody's
//! card into another lobby doesn't work either. The Minecraft token only ever
//! goes to Mojang.
//!
//! Offline players have no Mojang to vouch for them. Their username and
//! password together make a key, and their identity is the fingerprint of that
//! key: two people can both be called Steve, but only the password signs as
//! this Steve. Their identities can't be mistaken for Minecraft accounts.

use base64::{engine::general_purpose::STANDARD as B64, Engine};
use ring::{rand::SystemRandom, signature};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;

/// Keeps a card signature from ever meaning anything else (chat messages are
/// signed with the same key).
const DOMAIN: &[u8] = b"soul-client/card/1\n";
const OFFLINE_DOMAIN: &[u8] = b"soul-client/offline-card/1\n";

/// Everything a player shows to others. Signed as one piece.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Default)]
pub struct Card {
    /// EOS user that owns the lobby this card is shown in.
    pub p: String,
    /// Minecraft UUID or offline identity, 32 lowercase hex digits.
    pub u: String,
    /// Name.
    pub n: String,
    /// When it was made (ms).
    pub t: u64,
    /// "game" or "launcher"; empty when the player hides it.
    #[serde(default)]
    pub s: String,
    /// Slot -> cosmetic id.
    #[serde(default)]
    pub l: HashMap<String, String>,
    /// Key for private messages (invites), base64.
    #[serde(default)]
    pub x: String,
    /// Tags of the friends this player has.
    #[serde(default)]
    pub f: Vec<String>,
    /// Tags of the players they sent a request to.
    #[serde(default)]
    pub r: Vec<String>,
    /// Invites: friend tag -> sealed server address.
    #[serde(default)]
    pub i: HashMap<String, String>,
}

/// A certificate from Mojang: proof that `key` belongs to a Minecraft account
/// until it expires.
pub struct Certificate {
    key: signature::RsaKeyPair,
    public: Vec<u8>,
    mojang: String,
    pub expires: u64,
    pub refresh_at: u64,
}

pub struct Roots(Vec<Vec<u8>>);

pub fn now_ms() -> u64 {
    std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map(|d| d.as_millis() as u64).unwrap_or(0)
}

pub fn plain_uuid(uuid: &str) -> Option<String> {
    let s: String = uuid.chars().filter(|c| *c != '-').collect::<String>().to_lowercase();
    (s.len() == 32 && s.chars().all(|c| c.is_ascii_hexdigit())).then_some(s)
}

/// Letters, digits and _: also keeps odd text out of the friend list.
pub fn valid_name(name: &str) -> bool {
    (1..=16).contains(&name.len()) && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_')
}

fn sha256(domain: &str, data: &[u8]) -> [u8; 32] {
    let d = ring::digest::digest(&ring::digest::SHA256, &[domain.as_bytes(), data].concat());
    d.as_ref().try_into().expect("32 bytes")
}

/// The key behind an offline login. Slow on purpose: everybody can see the
/// public half, so guessing passwords against it has to be expensive.
pub fn offline_seed(name: &str, password: &str) -> Result<[u8; 32], String> {
    let salt = sha256("soul-client/offline-login\n", name.to_lowercase().as_bytes());
    let params = argon2::Params::new(64 * 1024, 3, 1, Some(32)).map_err(|e| e.to_string())?;
    let mut seed = [0; 32];
    argon2::Argon2::new(argon2::Algorithm::Argon2id, argon2::Version::V0x13, params)
        .hash_password_into(password.as_bytes(), &salt, &mut seed)
        .map_err(|e| e.to_string())?;
    Ok(seed)
}

/// Shaped like a UUID of version 8. Mojang's are version 4, so the two never mix.
fn offline_id(public: &[u8]) -> String {
    let mut b = sha256("soul-client/offline-id\n", public);
    b[6] = b[6] & 0x0f | 0x80;
    b[8] = b[8] & 0x3f | 0x80;
    crate::download::hex(&b[..16])
}

pub fn is_offline(uuid: &str) -> bool {
    uuid.as_bytes().get(12) == Some(&b'8')
}

/// Without letters that look like others (I, L, O) and U.
const UID_LETTERS: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";

/// Short code to give to friends: "7K2F-9QXA-M3TD".
pub fn uid(uuid: &str) -> String {
    let d = sha256("soul-client/uid\n", uuid.as_bytes());
    let bits = u64::from_be_bytes(d[..8].try_into().expect("8 bytes"));
    let mut out = String::new();
    for i in 0..12 {
        if i > 0 && i % 4 == 0 {
            out.push('-');
        }
        out.push(UID_LETTERS[(bits >> (59 - 5 * i) & 31) as usize] as char);
    }
    out
}

/// A UID as somebody typed it. The dash tells it from a Minecraft name.
pub fn read_uid(text: &str) -> Option<String> {
    if !text.contains('-') {
        return None;
    }
    let s: String = text
        .to_uppercase()
        .chars()
        .filter(|c| *c != '-' && *c != ' ')
        .map(|c| match c {
            'O' => '0',
            'I' | 'L' => '1',
            c => c,
        })
        .collect();
    (s.len() == 12 && s.bytes().all(|b| UID_LETTERS.contains(&b))).then(|| format!("{}-{}-{}", &s[..4], &s[4..8], &s[8..]))
}

/// The UUID this player has inside a game. Servers without Mojang give one
/// made from the name.
pub fn game_uuid(card: &Card) -> String {
    if is_offline(&card.u) {
        crate::accounts::offline_uuid(&card.n).replace('-', "")
    } else {
        card.u.clone()
    }
}

pub struct OfflineKey(signature::Ed25519KeyPair);

impl OfflineKey {
    pub fn new(seed: &[u8]) -> Result<OfflineKey, String> {
        signature::Ed25519KeyPair::from_seed_unchecked(seed).map(OfflineKey).map_err(|_| "The saved login is damaged. Log in again.".into())
    }

    fn public(&self) -> &[u8] {
        use signature::KeyPair;
        self.0.public_key().as_ref()
    }

    pub fn id(&self) -> String {
        offline_id(self.public())
    }

    fn seal(&self, card: &Card) -> Result<Vec<(String, String)>, String> {
        let json = serde_json::to_string(card).map_err(|e| e.to_string())?;
        let sig = self.0.sign(&[OFFLINE_DOMAIN, json.as_bytes()].concat());
        Ok(vec![
            ("d".into(), json),
            ("k".into(), B64.encode(self.public())),
            ("m".into(), "offline".into()),
            ("e".into(), "0".into()),
            ("g".into(), B64.encode(sig)),
        ])
    }
}

/// Epic keeps 1000 letters per attribute; a long friend list needs more.
const PIECE: usize = 950;
const PIECES: [&str; 5] = ["d", "d1", "d2", "d3", "d4"];

fn split(attrs: Vec<(String, String)>) -> Result<Vec<(String, String)>, String> {
    let mut out = vec![];
    for (k, v) in attrs {
        if k != "d" {
            out.push((k, v));
            continue;
        }
        let letters: Vec<char> = v.chars().collect();
        let n = letters.len().div_ceil(PIECE);
        if n > PIECES.len() {
            return Err("Your profile is too long".into());
        }
        out.extend(letters.chunks(PIECE).zip(PIECES).map(|(c, k)| (k.to_string(), c.iter().collect())));
        out.push(("z".into(), n.to_string()));
    }
    Ok(out)
}

fn join(attrs: &HashMap<String, String>) -> Option<HashMap<String, String>> {
    let n = attrs.get("z").map_or(Some(1), |z| z.parse::<usize>().ok())?;
    let mut all = attrs.clone();
    let text: Option<String> = PIECES.get(..n)?.iter().map(|k| attrs.get(*k).map(String::as_str)).collect();
    all.insert("d".into(), text?);
    Some(all)
}

/// What we sign our own card with.
pub enum Key {
    Mojang(Certificate),
    Offline(OfflineKey),
}

impl Key {
    pub fn refresh_at(&self) -> u64 {
        match self {
            Key::Mojang(c) => c.refresh_at,
            Key::Offline(_) => u64::MAX,
        }
    }

    /// Lobby attributes that prove `card`.
    pub fn seal(&self, card: &Card) -> Result<Vec<(String, String)>, String> {
        split(match self {
            Key::Mojang(c) => c.seal(card),
            Key::Offline(k) => k.seal(card),
        }?)
    }
}

fn check_offline(owner: &str, attrs: &HashMap<String, String>) -> Option<Card> {
    let json = attrs.get("d")?;
    let public = B64.decode(attrs.get("k")?).ok()?;
    let sig = B64.decode(attrs.get("g")?).ok()?;
    let card: Card = serde_json::from_str(json).ok()?;
    if card.p != owner || card.u != offline_id(&public) || !valid_name(&card.n) {
        return None;
    }
    signature::UnparsedPublicKey::new(&signature::ED25519, public).verify(&[OFFLINE_DOMAIN, json.as_bytes()].concat(), &sig).ok()?;
    Some(card)
}

fn pem(text: &str) -> Result<Vec<u8>, String> {
    let body: String = text.lines().filter(|l| !l.starts_with("-----")).map(str::trim).collect();
    B64.decode(body).map_err(|_| "Mojang sent an unreadable key".into())
}

/// ring wants the bare RSA key; Mojang sends it wrapped with an algorithm id
/// (always the same 24-byte header for keys of this size).
fn bare_rsa(der: &[u8]) -> Option<&[u8]> {
    const RSA: [u8; 15] = [0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86, 0x48, 0x86, 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00];
    (der.len() > 24 && der[..2] == [0x30, 0x82] && der[4..19] == RSA && der[19..21] == [0x03, 0x82] && der[23] == 0).then(|| &der[24..])
}

/// What Mojang signs: the account, the expiry and the key.
fn certificate_payload(uuid: &str, expires: u64, public: &[u8]) -> Option<Vec<u8>> {
    let mut out = u128::from_str_radix(uuid, 16).ok()?.to_be_bytes().to_vec();
    out.extend(expires.to_be_bytes());
    out.extend(public);
    Some(out)
}

fn card_payload(json: &str) -> Vec<u8> {
    [DOMAIN, json.as_bytes()].concat()
}

/// "2026-12-28T10:20:30.123456Z" to milliseconds.
fn parse_time(s: &str) -> Option<u64> {
    let s = s.strip_suffix('Z')?;
    let (date, time) = s.split_once('T')?;
    let mut d = date.split('-').map(|x| x.parse::<i64>());
    let (y, m, day) = (d.next()?.ok()?, d.next()?.ok()?, d.next()?.ok()?);
    let (hms, frac) = time.split_once('.').unwrap_or((time, "0"));
    let mut t = hms.split(':').map(|x| x.parse::<i64>());
    let (h, min, sec) = (t.next()?.ok()?, t.next()?.ok()?, t.next()?.ok()?);
    if !(1..=12).contains(&m) || !(1..=31).contains(&day) || !frac.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let ms: i64 = format!("{frac:0<3}")[..3].parse().ok()?;
    // days since 1970, http://howardhinnant.github.io/date_algorithms.html
    let y2 = if m <= 2 { y - 1 } else { y };
    let era = y2.div_euclid(400);
    let yoe = y2.rem_euclid(400);
    let doy = (153 * ((m + 9) % 12) + 2) / 5 + day - 1;
    let days = era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468;
    u64::try_from(((days * 24 + h) * 60 + min) * 60_000 + sec * 1000 + ms).ok()
}

impl Roots {
    pub async fn fetch(http: &reqwest::Client) -> Result<Roots, String> {
        #[cfg(debug_assertions)]
        if let Some(root) = super::testing::root_key() {
            return Ok(Roots(vec![root]));
        }
        let v: serde_json::Value = http
            .get(format!("{}/publickeys", crate::profile::SERVICES))
            .send()
            .await
            .and_then(|r| r.error_for_status())
            .map_err(|_| "Couldn't reach Mojang")?
            .json()
            .await
            .map_err(|_| "Mojang sent an unreadable answer")?;
        let keys: Vec<Vec<u8>> = v["playerCertificateKeys"]
            .as_array()
            .into_iter()
            .flatten()
            .filter_map(|k| B64.decode(k["publicKey"].as_str()?).ok())
            .collect();
        if keys.is_empty() {
            return Err("Mojang sent no keys".into());
        }
        Ok(Roots(keys))
    }

    fn signed(&self, payload: &[u8], sig: &[u8]) -> bool {
        self.0.iter().filter_map(|k| bare_rsa(k)).any(|key| {
            signature::UnparsedPublicKey::new(&signature::RSA_PKCS1_2048_8192_SHA1_FOR_LEGACY_USE_ONLY, key).verify(payload, sig).is_ok()
        })
    }

    /// The card inside `attrs`, if every link of the chain holds.
    pub fn check(&self, owner: &str, attrs: &HashMap<String, String>, now: u64) -> Option<Card> {
        let attrs = &join(attrs)?;
        if attrs.get("m")? == "offline" {
            return check_offline(owner, attrs);
        }
        let json = attrs.get("d")?;
        let public = B64.decode(attrs.get("k")?).ok()?;
        let mojang = B64.decode(attrs.get("m")?).ok()?;
        let sig = B64.decode(attrs.get("g")?).ok()?;
        let expires: u64 = attrs.get("e")?.parse().ok()?;
        let card: Card = serde_json::from_str(json).ok()?;
        if card.p != owner || expires <= now || plain_uuid(&card.u).as_deref() != Some(&card.u) || !valid_name(&card.n) {
            return None;
        }
        if !self.signed(&certificate_payload(&card.u, expires, &public)?, &mojang) {
            return None;
        }
        signature::UnparsedPublicKey::new(&signature::RSA_PKCS1_2048_8192_SHA256, bare_rsa(&public)?)
            .verify(&card_payload(json), &sig)
            .ok()?;
        Some(card)
    }
}

impl Certificate {
    /// Ask Mojang for this account's certificate. `token` is a Minecraft token.
    #[cfg_attr(not(test), allow(unused_variables))]
    pub async fn fetch(http: &reqwest::Client, uuid: &str, token: &str) -> Result<Certificate, String> {
        #[cfg(debug_assertions)]
        if let Some(v) = super::testing::certificate(uuid) {
            return Certificate::parse(&v);
        }
        let v: serde_json::Value = http
            .post(format!("{}/player/certificates", crate::profile::SERVICES))
            .bearer_auth(token)
            .header("content-length", "0")
            .send()
            .await
            .and_then(|r| r.error_for_status())
            .map_err(|_| "Mojang didn't confirm this account. Sign in again on the Account page.")?
            .json()
            .await
            .map_err(|_| "Mojang sent an unreadable answer")?;
        Certificate::parse(&v)
    }

    pub fn parse(v: &serde_json::Value) -> Result<Certificate, String> {
        let text = |v: &serde_json::Value| v.as_str().map(str::to_string).ok_or("Mojang sent an incomplete certificate");
        let private = pem(&text(&v["keyPair"]["privateKey"])?)?;
        let key = signature::RsaKeyPair::from_pkcs8(&private)
            .or_else(|_| signature::RsaKeyPair::from_der(&private))
            .map_err(|_| "Mojang sent an unreadable key")?;
        Ok(Certificate {
            key,
            public: pem(&text(&v["keyPair"]["publicKey"])?)?,
            mojang: text(&v["publicKeySignatureV2"])?.split_whitespace().collect(),
            expires: parse_time(&text(&v["expiresAt"])?).ok_or("Mojang sent an unreadable date")?,
            refresh_at: parse_time(&text(&v["refreshedAfter"])?).ok_or("Mojang sent an unreadable date")?,
        })
    }

    fn seal(&self, card: &Card) -> Result<Vec<(String, String)>, String> {
        let json = serde_json::to_string(card).map_err(|e| e.to_string())?;
        let mut sig = vec![0; self.key.public().modulus_len()];
        self.key
            .sign(&signature::RSA_PKCS1_SHA256, &SystemRandom::new(), &card_payload(&json), &mut sig)
            .map_err(|_| "Couldn't sign the profile")?;
        Ok(vec![
            ("d".into(), json),
            ("k".into(), B64.encode(&self.public)),
            ("m".into(), self.mojang.clone()),
            ("e".into(), self.expires.to_string()),
            ("g".into(), B64.encode(sig)),
        ])
    }
}

/// Short one-way tag, used so the public card doesn't list friends by name.
pub fn tag(kind: &str, parts: &[&str]) -> String {
    let mut text = format!("soul-client/{kind}");
    for p in parts {
        text.push('\n');
        text.push_str(p);
    }
    let d = ring::digest::digest(&ring::digest::SHA256, text.as_bytes());
    crate::download::hex(&d.as_ref()[..8])
}

/// Same tag whoever computes it: both friends carry it.
pub fn pair_tag(a: &str, b: &str) -> String {
    if a < b { tag("friend", &[a, b]) } else { tag("friend", &[b, a]) }
}

/// Tag that `to` searches for to find requests.
pub fn inbox_tag(to: &str) -> String {
    tag("inbox", &[to])
}

/// One key pair per launcher run, for messages only one friend can read.
pub struct Mailbox {
    secret: x25519_dalek::StaticSecret,
    pub public: String,
}

impl Mailbox {
    pub fn new() -> Mailbox {
        let mut seed = [0u8; 32];
        ring::rand::SecureRandom::fill(&SystemRandom::new(), &mut seed).expect("system random");
        let secret = x25519_dalek::StaticSecret::from(seed);
        let public = B64.encode(x25519_dalek::PublicKey::from(&secret).as_bytes());
        Mailbox { secret, public }
    }

    fn key(&self, other: &str) -> Option<ring::aead::LessSafeKey> {
        let other: [u8; 32] = B64.decode(other).ok()?.try_into().ok()?;
        let shared = self.secret.diffie_hellman(&x25519_dalek::PublicKey::from(other));
        if !shared.was_contributory() {
            return None;
        }
        let key = ring::digest::digest(&ring::digest::SHA256, &[b"soul-client/mail\n", &shared.as_bytes()[..]].concat());
        ring::aead::UnboundKey::new(&ring::aead::CHACHA20_POLY1305, key.as_ref()).ok().map(ring::aead::LessSafeKey::new)
    }

    pub fn seal(&self, to: &str, text: &str) -> Option<String> {
        let key = self.key(to)?;
        let mut nonce = [0u8; 12];
        ring::rand::SecureRandom::fill(&SystemRandom::new(), &mut nonce).ok()?;
        let mut data = text.as_bytes().to_vec();
        key.seal_in_place_append_tag(ring::aead::Nonce::assume_unique_for_key(nonce), ring::aead::Aad::empty(), &mut data).ok()?;
        Some(B64.encode([&nonce[..], &data].concat()))
    }

    pub fn open(&self, from: &str, sealed: &str) -> Option<String> {
        let raw = B64.decode(sealed).ok()?;
        let (nonce, data) = raw.split_at_checked(12)?;
        let mut data = data.to_vec();
        let text = self
            .key(from)?
            .open_in_place(ring::aead::Nonce::try_assume_unique_for_key(nonce).ok()?, ring::aead::Aad::empty(), &mut data)
            .ok()?;
        String::from_utf8(text.to_vec()).ok()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const ALICE: &str = "aaaaaaaa11114111a111aaaaaaaaaaaa";
    const BOB: &str = "bbbbbbbb11114111a111bbbbbbbbbbbb";

    /// Certificates shaped like Mojang's, signed by a throwaway root whose
    /// private half was never kept.
    fn certificate(uuid: &str) -> Certificate {
        let text = if uuid == ALICE { include_str!("testdata/aaaaaaaa11114111a111aaaaaaaaaaaa.json") } else { include_str!("testdata/bbbbbbbb11114111a111bbbbbbbbbbbb.json") };
        Certificate::parse(&serde_json::from_str(text).unwrap()).unwrap()
    }

    fn roots() -> Roots {
        Roots(vec![include_bytes!("testdata/root.pub.der").to_vec()])
    }

    fn card(uuid: &str, owner: &str) -> Card {
        Card { p: owner.into(), u: uuid.into(), n: "Alice".into(), t: 1, ..Card::default() }
    }

    fn attrs(cert: &Certificate, card: &Card) -> HashMap<String, String> {
        cert.seal(card).unwrap().into_iter().collect()
    }

    #[test]
    fn real_card_is_believed() {
        let c = card(ALICE, "epic1");
        assert_eq!(roots().check("epic1", &attrs(&certificate(ALICE), &c), now_ms()), Some(c));
    }

    #[test]
    fn nobody_can_be_somebody_else() {
        let now = now_ms();
        let good = attrs(&certificate(ALICE), &card(ALICE, "epic1"));
        // Alice's card copied into another player's lobby.
        assert!(roots().check("epic2", &good, now).is_none());
        // Bob signs a card that says he is Alice, with his own certificate...
        assert!(roots().check("epic2", &attrs(&certificate(BOB), &card(ALICE, "epic2")), now).is_none());
        // ...or with Alice's public certificate, which he can see.
        let mut stolen = attrs(&certificate(BOB), &card(ALICE, "epic2"));
        for k in ["k", "m", "e"] {
            stolen.insert(k.into(), good[k].clone());
        }
        assert!(roots().check("epic2", &stolen, now).is_none());
        // Changed after signing.
        let mut edited = good.clone();
        edited.insert("d".into(), good["d"].replace("Alice", "Alicf"));
        assert!(roots().check("epic1", &edited, now).is_none());
        // Expired, or a longer life claimed than Mojang gave.
        assert!(roots().check("epic1", &good, u64::MAX).is_none());
        let mut longer = good.clone();
        longer.insert("e".into(), "9070908800123".into());
        assert!(roots().check("epic1", &longer, now).is_none());
        // Signed by somebody who isn't Mojang.
        let other = Roots(vec![B64.decode(&good["k"]).unwrap()]);
        assert!(other.check("epic1", &good, now).is_none());
        for k in ["d", "k", "m", "e", "g"] {
            let mut missing = good.clone();
            missing.insert(k.into(), "AAAA".into());
            assert!(roots().check("epic1", &missing, now).is_none(), "{k}");
        }
    }

    #[test]
    fn offline_players_are_their_password() {
        let key = |name, password| OfflineKey::new(&offline_seed(name, password).unwrap()).unwrap();
        let steve = key("Steve", "correct horse");
        // The same login gives the same player on every PC...
        assert_eq!(steve.id(), key("steve", "correct horse").id());
        // ...another password or name somebody else.
        let thief = key("Steve", "wrong horse");
        assert_ne!(steve.id(), thief.id());
        assert_ne!(steve.id(), key("Alex", "correct horse").id());
        assert!(is_offline(&steve.id()) && !is_offline(ALICE));

        let show = |k: &OfflineKey, u: &str| -> HashMap<String, String> { k.seal(&Card { n: "Steve".into(), ..card(u, "epic1") }).unwrap().into_iter().collect() };
        let good = show(&steve, &steve.id());
        assert_eq!(roots().check("epic1", &good, now_ms()).unwrap().u, steve.id());
        assert!(roots().check("epic2", &good, now_ms()).is_none());
        // Without the password nobody can be this Steve, or a Minecraft account.
        assert!(roots().check("epic1", &show(&thief, &steve.id()), now_ms()).is_none());
        assert!(roots().check("epic1", &show(&thief, ALICE), now_ms()).is_none());
        let mut stolen = show(&thief, &steve.id());
        stolen.insert("k".into(), good["k"].clone());
        assert!(roots().check("epic1", &stolen, now_ms()).is_none());
        let mut edited = good.clone();
        edited.insert("d".into(), good["d"].replace("Steve", "Stevf"));
        assert!(roots().check("epic1", &edited, now_ms()).is_none());
    }

    #[test]
    fn long_friend_lists_fit() {
        let key = Key::Mojang(certificate(ALICE));
        let c = Card { f: (0..100).map(|i| tag("friend", &[&i.to_string()])).collect(), ..card(ALICE, "epic1") };
        let mut attrs: HashMap<String, String> = key.seal(&c).unwrap().into_iter().collect();
        assert!(attrs.values().all(|v| v.len() <= 1000));
        attrs.insert("d4".into(), "left over from a longer card".into());
        assert_eq!(roots().check("epic1", &attrs, now_ms()), Some(c));
        attrs.remove("d1");
        assert!(roots().check("epic1", &attrs, now_ms()).is_none());
    }

    #[test]
    fn uids() {
        let u = uid(ALICE);
        assert_eq!((u.len(), read_uid(&u)), (14, Some(u.clone())));
        assert_eq!(read_uid(&format!(" {} ", u.to_lowercase())), Some(u.clone()));
        assert_ne!(u, uid(BOB));
        assert_eq!(read_uid("Steve_123456"), None);
        assert_eq!(read_uid("ABC-DEF"), None);
    }

    #[test]
    fn times() {
        assert_eq!(parse_time("1970-01-01T00:00:00Z"), Some(0));
        assert_eq!(parse_time("2026-02-28T23:59:59.5Z"), Some(1772323199500));
        assert_eq!(parse_time("2099-01-01T00:00:00.123456Z"), Some(4070908800123));
        assert_eq!(parse_time("yesterday"), None);
    }

    #[test]
    fn invites_are_private() {
        let (a, b, eve) = (Mailbox::new(), Mailbox::new(), Mailbox::new());
        let sealed = a.seal(&b.public, "play.example.net").unwrap();
        assert_eq!(b.open(&a.public, &sealed).as_deref(), Some("play.example.net"));
        assert_eq!(eve.open(&a.public, &sealed), None);
        assert_eq!(b.open(&eve.public, &sealed), None);
    }

    #[test]
    fn tags() {
        assert_eq!(pair_tag(ALICE, BOB), pair_tag(BOB, ALICE));
        assert_ne!(inbox_tag(ALICE), inbox_tag(BOB));
        assert_eq!(plain_uuid("AAAAAAAA-1111-4111-a111-aaaaaaaaaaaa").as_deref(), Some(ALICE));
        assert_eq!(plain_uuid("../../etc"), None);
    }
}
