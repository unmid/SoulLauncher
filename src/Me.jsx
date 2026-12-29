import { Character, Coins, officialCape, useCatalog, useProfile } from './Character.jsx'
import { IconCape } from './icons.jsx'

/** The player on the home page, with the Locker and the coins, like in the game. */
export default function Me({ social, activeAccount, navigate }) {
  const catalog = useCatalog()
  const [profile] = useProfile(activeAccount)
  if (!catalog || !activeAccount) return null
  const on = Boolean(social.me)
  return (
    <aside className="home-me">
      <Character look={on ? social.look : NOTHING} official={officialCape(profile)} catalog={catalog} skin={profile?.activeSkinData} sway className="home-me-canvas" />
      <button className="btn" onClick={() => navigate('locker')}><IconCape size={15} /> Locker</button>
      {on && <Coins n={social.coins} />}
    </aside>
  )
}
const NOTHING = {}
