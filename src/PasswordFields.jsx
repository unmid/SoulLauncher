/** Password twice, because nobody can reset it. value: { a, b } */
export default function PasswordFields({ value, onChange }) {
  const { a, b } = value
  const problem = a && a.length < 8 ? 'At least 8 characters' : b && a !== b ? 'The passwords are different' : ''
  return (
    <>
      <input className="input" type="password" value={a} onChange={(e) => onChange({ a: e.target.value, b })} placeholder="Password" aria-label="Password" autoComplete="new-password" />
      <input className="input" type="password" value={b} onChange={(e) => onChange({ a, b: e.target.value })} placeholder="Password again" aria-label="Password again" autoComplete="new-password" />
      <div className={`field-hint ${problem ? 'bad' : ''}`}>{problem || 'Remember it. A forgotten password can’t be reset.'}</div>
    </>
  )
}

export const passwordReady = ({ a, b }) => a.length >= 8 && a === b
