import { useEffect, useRef, useState } from 'react'

const CLIPS = ['rain', 'camp', 'sakura', 'cafe'].map((n) => `./backgrounds/${n}.mp4`)
const other = (now) => {
  const rest = CLIPS.filter((c) => c !== now)
  return rest[Math.floor(Math.random() * rest.length)]
}

/** Silent looping scenes behind the launcher, in random order. Gone while a game needs the PC. */
export default function Background({ on, still }) {
  const [clips, setClips] = useState(() => [other()])
  const [seen, setSeen] = useState(!document.hidden)
  const box = useRef(null)

  useEffect(() => {
    const look = () => setSeen(!document.hidden)
    document.addEventListener('visibilitychange', look)
    return () => document.removeEventListener('visibilitychange', look)
  }, [])

  const live = on && seen
  useEffect(() => {
    if (!live || still) return undefined
    let drop
    const timer = setTimeout(() => {
      setClips((c) => [c.at(-1), other(c.at(-1))])
      drop = setTimeout(() => setClips((c) => c.slice(-1)), 2000) // the new one has faded in
    }, 45000 + Math.random() * 45000)
    return () => { clearTimeout(timer); clearTimeout(drop); setClips((c) => c.slice(-1)) }
  }, [live, still, clips.at(-1)]) // eslint-disable-line react-hooks/exhaustive-deps

  if (!live) return null
  return (
    <div className="scene" aria-hidden="true" ref={box}>
      {clips.map((src) => <video key={src} src={src} autoPlay={!still} loop muted playsInline disablePictureInPicture preload="auto" />)}
    </div>
  )
}
