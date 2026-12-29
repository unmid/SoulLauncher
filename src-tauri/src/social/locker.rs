//! What one player owns: friends, play time, coins, bought and equipped cosmetics.
//! One file per Minecraft account, next to the launcher's other data.

use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::OnceLock;

pub const MAX_FRIENDS: usize = 100;
pub const MAX_SENT: usize = 30;
/// A day counts once this much of it was played.
const DAY_COUNTS_AFTER: u64 = 10 * 60;

#[derive(Debug, Deserialize)]
pub struct Item {
    pub id: String,
    pub slot: String,
    pub name: String,
    pub price: u64,
    /// Can't be bought, only won.
    #[serde(default)]
    pub wheel: bool,
    /// Worn instead of a cape, never with one.
    #[serde(default)]
    pub wings: bool,
}

/// Slot and item that can't be worn together with this one.
fn clash(item: &Item, look: &HashMap<String, String>) -> Option<&'static str> {
    let has_wings = || look.get("back").and_then(|id| catalog().get(id)).is_some_and(|b| b.wings);
    match item.slot.as_str() {
        "back" if item.wings => Some("cape"),
        "cape" if has_wings() => Some("back"),
        _ => None,
    }
}

/// Everything with a price. Prizes of the wheel stay with who won them.
fn giftable(id: &str) -> Option<&'static Item> {
    catalog().get(id).filter(|i| i.price > 0 && !i.wheel)
}
const MAX_WAITING: usize = 20;

/// Playing gives 10 coins an hour.
const SECONDS_PER_COIN: u64 = 360;

/// The daily wheel: coins and how often they come, out of 1000 spins.
/// The one spin that is left wins a cosmetic nobody can buy.
pub const WHEEL: [(u64, u32); 7] = [(2, 380), (5, 300), (8, 160), (12, 100), (25, 45), (50, 12), (100, 2)];
pub const WHEEL_ITEM: usize = WHEEL.len();
/// Instead of the cosmetic, once somebody has them all.
const ALL_WON: u64 = 500;

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
pub struct Spin {
    /// Place in WHEEL, or WHEEL_ITEM.
    pub place: usize,
    pub coins: u64,
    pub item: Option<String>,
    /// Counts up, so the same prize twice is still news.
    pub n: u64,
}

/// One finished game or visit, for the profile.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(default)]
pub struct Played {
    pub server: String,
    pub game: String,
    pub map: String,
    /// "won", "lost" or empty.
    pub result: String,
    /// "Kills: 5"
    pub lines: Vec<String>,
    pub minutes: u64,
    /// When it ended (ms).
    pub t: u64,
}

/// What a friend shares about themselves; also kept to show while they are offline.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(default)]
pub struct Activity {
    /// Online since (ms).
    pub on: u64,
    /// Minutes played today.
    pub today: u64,
    pub server: String,
    pub game: String,
    pub map: String,
    /// In this game since (ms).
    pub since: u64,
    pub lines: Vec<String>,
    pub recent: Vec<Played>,
    /// Last heard of (ms, our clock).
    pub seen: u64,
}

/// A cosmetic one friend bought for another.
#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq)]
#[serde(default)]
pub struct Gift {
    /// Random name, so a gift that arrives twice counts once.
    pub n: String,
    /// The friend on the other side.
    pub friend: String,
    pub item: String,
    pub t: u64,
    /// Coins instead, because the player already had the item.
    pub coins: u64,
    pub opened: bool,
}

fn clean(s: &str, max: usize) -> String {
    s.chars().filter(|c| !c.is_control() && *c != '\u{a7}').take(max).collect::<String>().trim().to_string()
}

impl Played {
    /// Whatever a game or another player sent, cut down to something harmless.
    pub fn tidy(mut self) -> Played {
        self.server = clean(&self.server, 60);
        self.game = clean(&self.game, 32);
        self.map = clean(&self.map, 32);
        if self.result != "won" && self.result != "lost" {
            self.result.clear();
        }
        self.lines.truncate(6);
        self.lines.iter_mut().for_each(|l| *l = clean(l, 40));
        self
    }
}

impl Activity {
    pub fn tidy(mut self) -> Activity {
        self.server = clean(&self.server, 60);
        self.game = clean(&self.game, 32);
        self.map = clean(&self.map, 32);
        self.lines.truncate(8);
        self.lines.iter_mut().for_each(|l| *l = clean(l, 40));
        self.recent.truncate(MAX_RECENT);
        self.recent = std::mem::take(&mut self.recent).into_iter().map(Played::tidy).collect();
        self
    }
}

pub const MAX_RECENT: usize = 10;

#[derive(Deserialize)]
struct Catalog {
    items: Vec<Item>,
}

/// The same catalog the Locker page and the game read.
pub fn catalog() -> &'static HashMap<String, Item> {
    static ALL: OnceLock<HashMap<String, Item>> = OnceLock::new();
    ALL.get_or_init(|| {
        let c: Catalog = serde_json::from_str(include_str!("../../../public/cosmetics/catalog.json")).expect("cosmetics catalog");
        c.items.into_iter().map(|i| (i.id.clone(), i)).collect()
    })
}

/// Only what this version of Soul can draw, in the slot it belongs to.
pub fn known_look(look: &HashMap<String, String>) -> HashMap<String, String> {
    look.iter()
        .filter(|(slot, id)| catalog().get(*id).is_some_and(|i| i.slot == **slot && (i.slot != "cape" || clash(i, look).is_none())))
        .map(|(a, b)| (a.clone(), b.clone()))
        .collect()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Person {
    pub uuid: String,
    pub name: String,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Locker {
    pub friends: Vec<Person>,
    /// Requests waiting for the other side.
    pub sent: Vec<Person>,
    /// Requests from others that wait for an answer.
    pub received: Vec<Person>,
    /// Requests this player said no to.
    pub declined: Vec<String>,
    pub look: HashMap<String, String>,
    pub seconds: u64,
    pub days: u32,
    /// Most friends at one time: losing one doesn't take an item away.
    pub best_friends: u32,
    /// Bought or won.
    pub owned: Vec<String>,
    pub spent: u64,
    /// Coins from the wheel.
    pub won: u64,
    /// Paid for, but the friend hasn't got it yet.
    pub gifts_out: Vec<Gift>,
    /// From friends, newest last.
    pub gifts_in: Vec<Gift>,
    /// Day of the last spin.
    spin_day: u64,
    pub spin: Spin,
    pub recent: Vec<Played>,
    /// Last news of each friend.
    pub news: HashMap<String, Activity>,
    today: u64,
    today_seconds: u64,
    check: String,
}

fn path(root: &Path, uuid: &str) -> PathBuf {
    root.join("social").join(format!("{uuid}.json"))
}

impl Locker {
    /// Not a lock, only a speed bump: editing the hours in Notepad resets them.
    fn checksum(&self, uuid: &str) -> String {
        let key = ring::hmac::Key::new(ring::hmac::HMAC_SHA256, option_env!("EOS_CLIENT_SECRET").unwrap_or("soul").as_bytes());
        let mut text = format!("{uuid}|{}|{}|{}|{}|{}", self.seconds, self.days, self.best_friends, self.today, self.today_seconds);
        // Files from before coins existed stay valid.
        if !self.owned.is_empty() || self.spent + self.won + self.spin_day > 0 {
            text += &format!("|{}|{}|{}|{}", self.owned.join(","), self.spent, self.won, self.spin_day);
        }
        for g in &self.gifts_out {
            text += &format!("|{}>{}", g.item, g.friend);
        }
        crate::download::hex(ring::hmac::sign(&key, text.as_bytes()).as_ref())
    }

    pub fn load(root: &Path, uuid: &str) -> Result<Locker, String> {
        let mut l: Locker = crate::store::load_json_checked(&path(root, uuid))?;
        if l.check != l.checksum(uuid) {
            l.seconds = 0;
            l.days = 0;
            l.best_friends = 0;
            l.today = 0;
            l.today_seconds = 0;
            l.owned.clear();
            l.spent = 0;
            l.won = 0;
            l.spin_day = 0;
            l.gifts_out.clear();
        }
        l.look = known_look(&l.look);
        let locked: Vec<String> = l.look.values().filter(|id| !l.owns(id)).cloned().collect();
        l.look.retain(|_, id| !locked.contains(id));
        Ok(l)
    }

    pub fn save(&mut self, root: &Path, uuid: &str) -> Result<(), String> {
        self.check = self.checksum(uuid);
        crate::store::save_json(&path(root, uuid), self)
    }

    pub fn owns(&self, id: &str) -> bool {
        catalog().get(id).is_some_and(|i| i.price == 0 && !i.wheel) || self.owned.iter().any(|o| o == id)
    }

    pub fn coins(&self) -> u64 {
        (self.seconds / SECONDS_PER_COIN + self.won).saturating_sub(self.spent)
    }

    pub fn buy(&mut self, id: &str) -> Result<&'static Item, String> {
        let item = catalog().get(id).ok_or("That item doesn't exist")?;
        if self.owns(id) {
            return Err(format!("You already have {}", item.name));
        }
        if item.wheel {
            return Err(format!("{} can only be won on the wheel", item.name));
        }
        let missing = item.price.saturating_sub(self.coins());
        if missing > 0 {
            return Err(format!("You need {missing} more Soul Coins for {}", item.name));
        }
        self.spent += item.price;
        self.owned.push(id.into());
        Ok(item)
    }

    /// Buy an item for a friend. It waits here until their launcher has it.
    pub fn gift(&mut self, id: &str, friend: &str, n: String, now: u64) -> Result<&'static Item, String> {
        let item = giftable(id).ok_or("That can't be given away")?;
        if self.gifts_out.len() >= MAX_WAITING {
            return Err("Too many gifts are still on their way. Wait until your friends are online.".into());
        }
        if self.gifts_out.iter().any(|g| g.friend == friend && g.item == id) {
            return Err(format!("{} is already on its way", item.name));
        }
        let missing = item.price.saturating_sub(self.coins());
        if missing > 0 {
            return Err(format!("You need {missing} more Soul Coins to give {}", item.name));
        }
        self.spent += item.price;
        self.gifts_out.push(Gift { n, friend: friend.into(), item: id.into(), t: now, ..Gift::default() });
        Ok(item)
    }

    /// A gift arrived. False if it was here before or makes no sense.
    pub fn receive(&mut self, n: &str, id: &str, friend: &str, now: u64) -> bool {
        let Some(item) = giftable(id) else { return false };
        if n.is_empty() || n.len() > 40 || self.gifts_in.iter().any(|g| g.n == n) {
            return false;
        }
        let coins = if self.owns(id) { item.price } else { 0 };
        self.won += coins;
        if coins == 0 {
            self.owned.push(id.into());
        }
        self.gifts_in.push(Gift { n: n.into(), friend: friend.into(), item: id.into(), t: now, coins, opened: false });
        let extra = self.gifts_in.len().saturating_sub(200);
        self.gifts_in.drain(..extra);
        true
    }

    /// The friendship ended. Gifts that never arrived are paid back.
    pub fn drop_friend(&mut self, uuid: &str) {
        self.friends.retain(|p| p.uuid != uuid);
        let (back, stay) = std::mem::take(&mut self.gifts_out).into_iter().partition(|g: &Gift| g.friend == uuid);
        self.gifts_out = stay;
        for g in back {
            self.spent = self.spent.saturating_sub(catalog().get(&g.item).map_or(0, |i| i.price));
        }
    }

    pub fn can_spin(&self, today: u64) -> bool {
        today > self.spin_day
    }

    /// One turn of the wheel. `roll` is a random number below 1000, `pick` any random number.
    pub fn spin(&mut self, today: u64, roll: u32, pick: u32) -> Result<Spin, String> {
        if !self.can_spin(today) {
            return Err("You already spun today".into());
        }
        self.spin_day = today;
        let mut left = roll;
        let mut spin = Spin { place: WHEEL_ITEM, n: self.spin.n + 1, ..Spin::default() };
        for (place, (coins, chance)) in WHEEL.iter().enumerate() {
            if left < *chance {
                (spin.place, spin.coins) = (place, *coins);
                break;
            }
            left -= chance;
        }
        if spin.place == WHEEL_ITEM {
            let mut prizes: Vec<&String> = catalog().iter().filter(|(id, i)| i.wheel && !self.owns(id)).map(|(id, _)| id).collect();
            prizes.sort();
            if prizes.is_empty() {
                spin.coins = ALL_WON;
            } else {
                spin.item = Some(prizes[pick as usize % prizes.len()].clone());
                self.owned.extend(spin.item.clone());
            }
        }
        self.won += spin.coins;
        self.spin = spin.clone();
        Ok(spin)
    }

    pub fn today_minutes(&self, today: u64) -> u64 {
        if self.today == today { self.today_seconds / 60 } else { 0 }
    }

    pub fn remember(&mut self, p: Played) {
        self.recent.insert(0, p.tidy());
        self.recent.truncate(MAX_RECENT);
    }

    pub fn unlocked(&self) -> Vec<String> {
        let mut ids: Vec<String> = catalog().keys().filter(|id| self.owns(id)).cloned().collect();
        ids.sort();
        ids
    }

    /// Count play time. `today` is the day number.
    pub fn played(&mut self, seconds: u64, today: u64) {
        let l = self;
        {
            l.seconds += seconds;
            if l.today != today {
                l.today = today;
                l.today_seconds = 0;
            }
            let before = l.today_seconds;
            l.today_seconds += seconds;
            if before < DAY_COUNTS_AFTER && l.today_seconds >= DAY_COUNTS_AFTER {
                l.days += 1;
            }
        }
    }

    pub fn add_friend(&mut self, p: Person) {
        self.sent.retain(|s| s.uuid != p.uuid);
        self.received.retain(|s| s.uuid != p.uuid);
        self.declined.retain(|d| *d != p.uuid);
        if !self.is_friend(&p.uuid) {
            self.friends.push(p);
        }
        self.best_friends = self.best_friends.max(self.friends.len() as u32);
    }

    pub fn is_friend(&self, uuid: &str) -> bool {
        self.friends.iter().any(|f| f.uuid == uuid)
    }

    pub fn equip(&mut self, slot: &str, id: Option<&str>) -> Result<(), String> {
        match id {
            None => {
                self.look.remove(slot);
            }
            Some(id) => {
                let item = catalog().get(id).filter(|i| i.slot == slot).ok_or("That item doesn't exist")?;
                if !self.owns(id) {
                    return Err(format!("You don't have {} yet", item.name));
                }
                if let Some(other) = clash(item, &self.look) {
                    self.look.remove(other);
                }
                self.look.insert(slot.into(), id.into());
            }
        }
        Ok(())
    }

    /// Take off what would cover an official cape: a Soul cape or wings.
    pub fn uncover(&mut self) {
        self.look.remove("cape");
        if self.look.get("back").and_then(|id| catalog().get(id)).is_some_and(|b| b.wings) {
            self.look.remove("back");
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn person(n: u8) -> Person {
        Person { uuid: format!("{n:032x}"), name: format!("P{n}") }
    }

    #[test]
    fn official_cape_shows() {
        let mut l = Locker::default();
        let look = |s: &[(&str, &str)]| s.iter().map(|(a, b)| (a.to_string(), b.to_string())).collect::<HashMap<_, _>>();
        l.look = look(&[("cape", "cape_soul"), ("back", "back_katana"), ("hat", "hat_crown")]);
        l.uncover();
        assert_eq!(l.look, look(&[("back", "back_katana"), ("hat", "hat_crown")]));
        l.look = look(&[("back", "back_bat")]);
        l.uncover();
        assert!(l.look.is_empty());
    }

    #[test]
    fn gifts_arrive_once_and_come_back() {
        let root = std::env::temp_dir().join(format!("soul-gift-{}", uuid::Uuid::new_v4()));
        let (id, price) = catalog().values().filter(|i| i.price > 0 && !i.wheel).map(|i| (i.id.clone(), i.price)).min_by_key(|(_, p)| *p).unwrap();
        let prize = catalog().values().find(|i| i.wheel).unwrap().id.clone();
        let mut a = Locker { seconds: (2 * price + 1) * SECONDS_PER_COIN, ..Locker::default() };
        a.add_friend(Person { uuid: "b".into(), name: "B".into() });
        assert!(a.gift(&prize, "b", "0".into(), 1).is_err());
        a.gift(&id, "b", "1".into(), 1).unwrap();
        assert!(a.gift(&id, "b", "2".into(), 1).is_err(), "the same twice");
        assert_eq!(a.coins(), price + 1);
        assert!(!a.owns(&id));

        let mut b = Locker::default();
        assert!(b.receive("1", &id, "a", 2) && !b.receive("1", &id, "a", 3));
        assert!(b.owns(&id) && b.coins() == 0);
        assert!(!b.receive("9", &prize, "a", 3), "prizes can't be given");
        // Already there: worth its price.
        assert!(b.receive("2", &id, "a", 4));
        assert_eq!((b.coins(), b.gifts_in[1].coins), (price, price));

        // Survives a restart, and a removed friend pays back what never arrived.
        a.save(&root, "a").unwrap();
        let mut a = Locker::load(&root, "a").unwrap();
        assert_eq!(a.gifts_out.len(), 1);
        a.drop_friend("b");
        assert_eq!((a.coins(), a.gifts_out.len(), a.friends.len()), (2 * price + 1, 0, 0));
        let _ = std::fs::remove_dir_all(root);
    }

    #[test]
    fn wings_replace_the_cape() {
        let wings = catalog().values().find(|i| i.wings && !i.wheel).unwrap();
        let mut l = Locker::default();
        l.won = 10_000;
        l.buy(&wings.id).unwrap();
        l.equip("cape", Some("cape_soul")).unwrap();
        l.equip("back", Some(&wings.id)).unwrap();
        assert!(!l.look.contains_key("cape"));
        l.equip("cape", Some("cape_soul")).unwrap();
        assert!(!l.look.contains_key("back"));
        l.look.insert("back".into(), wings.id.clone());
        assert_eq!(known_look(&l.look).len(), 1, "the same for looks from others");
        l.equip("back", Some("back_pack")).unwrap();
        l.equip("cape", Some("cape_soul")).unwrap();
        assert_eq!(l.look.len(), 2, "a backpack and a cape go together");
    }

    #[test]
    fn catalog_is_sound() {
        assert!(catalog().len() >= 60);
        for i in catalog().values() {
            assert!(["cape", "hat", "face", "back", "aura", "badge"].contains(&i.slot.as_str()), "{}", i.id);
        }
        // Every slot has something from the first minute.
        for slot in ["cape", "hat", "face", "back", "aura", "badge"] {
            assert!(catalog().values().any(|i| i.slot == slot && Locker::default().owns(&i.id)), "{slot}");
        }
        assert!(catalog().values().filter(|i| i.wheel).count() >= 5);
        assert!(catalog().values().all(|i| !i.wheel || i.price == 0));
        assert_eq!(WHEEL.iter().map(|w| w.1).sum::<u32>(), 999, "one spin in a thousand wins a cosmetic");
    }

    #[test]
    fn coins_buy_items_once() {
        let mut l = Locker::default();
        let item = catalog().values().filter(|i| i.price > 0).min_by_key(|i| (i.price, &i.id)).unwrap();
        l.played(item.price * SECONDS_PER_COIN - 1, 1);
        assert_eq!(l.coins(), item.price - 1);
        assert!(l.buy(&item.id).unwrap_err().contains("1 more"));
        assert!(l.equip(&item.slot, Some(&item.id)).is_err());
        l.played(1, 1);
        l.buy(&item.id).unwrap();
        assert_eq!(l.coins(), 0);
        assert!(l.buy(&item.id).is_err());
        l.equip(&item.slot, Some(&item.id)).unwrap();
        assert!(l.equip("nonsense", Some(&item.id)).is_err());
        l.equip(&item.slot, None).unwrap();
        assert!(l.look.is_empty());
        let mut rich = Locker { won: 1_000_000, ..Locker::default() };
        assert!(rich.buy("cape_rift").unwrap_err().contains("wheel"));
    }

    #[test]
    fn one_spin_a_day() {
        let mut l = Locker::default();
        assert_eq!(l.spin(100, 0, 0).unwrap().coins, 2);
        assert!(l.spin(100, 0, 0).is_err());
        assert!(l.spin(99, 0, 0).is_err(), "setting the clock back");
        assert_eq!(l.spin(101, 998, 0).unwrap().coins, 100);
        assert_eq!(l.coins(), 102);
        let prizes = catalog().values().filter(|i| i.wheel).count() as u64;
        for d in 0..prizes {
            let s = l.spin(200 + d, 999, 12345).unwrap();
            assert!(l.owns(s.item.as_ref().unwrap()));
        }
        let s = l.spin(500, 999, 0).unwrap();
        assert_eq!((s.item, s.coins), (None, 500));
    }

    #[test]
    fn a_day_counts_once() {
        let mut l = Locker::default();
        l.played(599, 5);
        assert_eq!(l.days, 0);
        l.played(1, 5);
        l.played(5000, 5);
        assert_eq!(l.days, 1);
        l.played(700, 6);
        assert_eq!(l.days, 2);
    }

    #[test]
    fn edited_hours_are_reset_but_friends_stay() {
        let dir = std::env::temp_dir().join(format!("soul-locker-{}", uuid::Uuid::new_v4()));
        let mut l = Locker::default();
        l.played(100 * 3600, 1);
        l.add_friend(person(7));
        l.buy("hat_bucket").unwrap();
        l.save(&dir, "abc").unwrap();
        assert!(Locker::load(&dir, "abc").unwrap().owns("hat_bucket"));
        assert_eq!(Locker::load(&dir, "abc").unwrap().seconds, 360_000);
        // The same file under another account is worth nothing.
        std::fs::copy(path(&dir, "abc"), path(&dir, "other")).unwrap();
        assert_eq!(Locker::load(&dir, "other").unwrap().seconds, 0);
        let p = path(&dir, "abc");
        let edited = std::fs::read_to_string(&p).unwrap().replace("360000", "999999999");
        std::fs::write(&p, edited).unwrap();
        let back = Locker::load(&dir, "abc").unwrap();
        assert_eq!((back.seconds, back.coins(), back.owns("hat_bucket")), (0, 0, false));
        assert_eq!(back.friends, vec![person(7)]);
        let _ = std::fs::remove_dir_all(dir);
    }
}
