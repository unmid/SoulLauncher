import { useEffect, useMemo, useState } from 'react'
import { api } from './api.js'
import ModsBrowser from './ModsBrowser.jsx'
import Dropdown from './Dropdown.jsx'
import { useExit } from './useExit.js'
import { LOADER_META, LOADER_COLORS, LoaderMark, SPACE_ICONS, SpaceIcon, SPACE_COLORS, IconCheck, IconSearch, IconX, IconPlus, IconLayers } from './icons.jsx'

const STEPS = ['Game', 'Software', 'Content', 'Create']
const AUTO = 'auto'
// Fabric starts at 1.14; Legacy Fabric and Ornithe cover what came before.
const isOld = (mc) => /^1\.(\d+)/.test(mc) && Number(mc.split('.')[1]) < 14
const loaderFits = (key, mc) => !mc || !(key === 'fabric' || key === 'quilt' ? isOld(mc) : key === 'legacyfabric' || key === 'ornithe' ? !isOld(mc) : false)
const VERSION_CACHE_KEY = 'soul.versions.v1'

function readVersionCache() {
  try {
    const raw = JSON.parse(localStorage.getItem(VERSION_CACHE_KEY) || '[]')
    return Array.isArray(raw) ? raw : []
  } catch { return [] }
}

/**
 * New-Space / Edit-Space popup, rebuilt simple:
 * 4 slim steps, plain language, every step escapable offline
 * (cached versions, manual version typing, latest-loader fallback,
 * inline category creation). No global Enter hijack — Esc closes.
 */
export default function SpaceWizard({ existing = null, initialLoader = null, initialCategoryId = null, settings, onClose, onSaved, onSpaceCreated, notify }) {
  const isEdit = !!existing
  const [step, setStep] = useState(0)

  // --- game version (offline-proof) ---
  const [versions, setVersions] = useState(null) // null = loading
  const [versionsStale, setVersionsStale] = useState(false)
  const [installed, setInstalled] = useState(new Set())
  const [versionFilter, setVersionFilter] = useState('')
  const [versionKind, setVersionKind] = useState('release')
  const [mcVersion, setMcVersion] = useState(existing?.mcVersion || '')

  // --- software ---
  const [loader, setLoader] = useState(existing?.loader || initialLoader || 'fabric')
  const [loaderVersion, setLoaderVersion] = useState(existing?.loaderVersion || null)
  const [loaderVersions, setLoaderVersions] = useState([])
  const [loaderBusy, setLoaderBusy] = useState(false)
  const [loaderFailed, setLoaderFailed] = useState(false)
  const [loaderNone, setLoaderNone] = useState(false)
  const [manualLoader, setManualLoader] = useState('')
  // OneClient (Modrinth client pack): resolves its own Minecraft version.
  const [oneVersions, setOneVersions] = useState([])
  const [oneVersion, setOneVersion] = useState(null)
  // Soul Client: our own tuned build, one entry per supported Minecraft version.
  const [soulVersions, setSoulVersions] = useState([])
  const [soulVersion, setSoulVersion] = useState(null)

  // --- content + identity ---
  const [picked, setPicked] = useState([])
  const [name, setName] = useState(existing?.name || '')
  const [icon, setIcon] = useState(existing?.icon || 'crafting-table')
  const [color, setColor] = useState(existing?.color || SPACE_COLORS[0])
  const [categories, setCategories] = useState([])
  const [categoryId, setCategoryId] = useState(existing?.categoryId || initialCategoryId || null)
  const [newCatName, setNewCatName] = useState('')
  const [saving, setSaving] = useState(false)
  const [saveMsg, setSaveMsg] = useState('')
  const { closing, close } = useExit(onClose, 180)

  const offline = typeof navigator !== 'undefined' ? !navigator.onLine : false

  useEffect(() => {
    api.listGameVersions()
      .then((v) => {
        setVersions(v)
        try { localStorage.setItem(VERSION_CACHE_KEY, JSON.stringify(v)) } catch {}
      })
      .catch(() => {
        const cached = readVersionCache()
        setVersions(cached)
        setVersionsStale(true)
        if (!cached.length) notify('No internet. Type any Minecraft version below', 'error')
      })
    api.listInstalledVersions().then((v) => setInstalled(new Set(v))).catch(() => {})
    api.listCategories().then(setCategories).catch(() => {})
    if (existing) return
    api.listSoulClients()
      .then((list) => {
        const sorted = [...(list || [])].sort((a, b) => Number(!!b.featured) - Number(!!a.featured) || compareVersions(b.mcVersion, a.mcVersion))
        setSoulVersions(sorted)
        if (sorted.length) setSoulVersion((cur) => cur || sorted[0].id)
      })
      .catch(() => setSoulVersions([]))
    api.listModpackMcVersions('oneclient-modpack')
      .then((list) => {
        setOneVersions(list)
        if (list.length) setOneVersion((cur) => cur || list[0])
      })
      .catch(() => setOneVersions([]))
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!mcVersion || loader === 'vanilla' || loader === 'oneclient' || loader === 'soul') {
      setLoaderVersions([]); setLoaderVersion(null); setLoaderBusy(false); setLoaderFailed(false)
      return
    }
    let cancelled = false
    setLoaderBusy(true)
    setLoaderFailed(false)
    setLoaderNone(false)
    api.listLoaderVersions(loader, mcVersion)
      .then((list) => {
        if (cancelled) return
        // Editing must keep the Space's own loader build even when the list
        // (Forge only lists recommended + latest) doesn't contain it —
        // otherwise a simple rename silently switched Forge versions.
        const keepExisting = (cur) => isEdit && cur && cur === existing.loaderVersion
          && loader === existing.loader && mcVersion === existing.mcVersion
        setLoaderVersions(keepExisting(loaderVersion) && !list.includes(loaderVersion) ? [loaderVersion, ...list] : list)
        setLoaderVersion((cur) => (list.includes(cur) || keepExisting(cur) ? cur : null))
        setLoaderNone(list.length === 0)
        setLoaderBusy(false)
      })
      .catch(() => { if (!cancelled) { setLoaderVersions([]); setLoaderVersion(null); setLoaderFailed(true); setLoaderBusy(false) } })
    return () => { cancelled = true }
  }, [mcVersion, loader]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    const onKey = (e) => {
      // Never abandon a Space that is mid-install.
      if (e.key !== 'Escape' || saving) return
      close()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [close, saving])

  const kindOf = (v) => String(v.kind || v.type || '').toLowerCase().replace(/-/g, '_')
  const filteredVersions = useMemo(() => {
    if (!versions) return []
    const q = versionFilter.trim().toLowerCase()
    let list = q ? versions.filter((v) => v.id.toLowerCase().includes(q)) : versions
    if (versionKind === 'classic') list = list.filter((v) => ['old_beta', 'old_alpha'].includes(kindOf(v)))
    else if (versionKind !== 'all') list = list.filter((v) => kindOf(v) === versionKind)
    return list.slice().sort((a, b) => Number(installed.has(b.id)) - Number(installed.has(a.id)))
  }, [versions, versionFilter, versionKind, installed])

  const [vulkan, setVulkan] = useState(true)
  useEffect(() => { api.hasVulkan().then(setVulkan).catch(() => {}) }, [])
  const tooNew = !vulkan && Number(mcVersion.split('.')[0]) >= 26

  // A version change can rule the chosen loader out.
  useEffect(() => {
    if (!loaderFits(loader, mcVersion)) chooseLoader(isOld(mcVersion) ? 'ornithe' : 'fabric')
  }, [mcVersion]) // eslint-disable-line react-hooks/exhaustive-deps

  const needLoaderVer = loader !== 'vanilla' && loader !== 'oneclient' && loader !== 'soul'
  const effLoaderVersion = loaderVersion || manualLoader.trim() || null
  // "+ New category…" picked but not named yet — Create must not silently drop it.
  const newCatPending = categoryId === '__new__' && !newCatName.trim()

  // An empty answer (not a failed request) means the loader doesn't exist for this version.
  const noBuild = needLoaderVer && !loaderBusy && loaderNone && !effLoaderVersion
  const stepHint = [
    !mcVersion ? 'Pick a Minecraft version to continue' : '',
    loader === 'oneclient' && !oneVersion ? 'Checking OneClient builds…'
      : loader === 'soul' && !soulVersion ? 'Checking Soul Client builds…'
      : noBuild ? `There is no ${LOADER_META[loader]?.label} for Minecraft ${mcVersion}` : '',
    '',
    !name.trim() ? 'Give your Space a name to finish' : newCatPending ? 'Name the new category, or pick “No category”' : '',
  ]
  const canNext =
    step === 0 ? !!mcVersion :
    step === 1 ? !(loader === 'oneclient' && !oneVersion) && !(loader === 'soul' && !soulVersion) && !noBuild && !loaderBusy :
    step === 2 ? true :
    name.trim().length > 0 && !newCatPending

  const chooseLoader = (key) => {
    setLoader(key)
    setLoaderVersion(null)
    setManualLoader('')
    // OneClient pins its own Minecraft version, so it corrects step 0.
    if (key === 'oneclient') {
      const v = oneVersion || oneVersions[0] || null
      if (v) { setOneVersion(v); setMcVersion(v) }
    }
    if (key === 'soul') {
      const entry = soulVersions.find((v) => v.id === soulVersion) || soulVersions[0]
      if (entry) {
        setSoulVersion(entry.id)
        setMcVersion(entry.mcVersion)
        if (icon === 'crafting-table') setIcon('soul')
      }
    }
  }

  const createCategoryInline = async () => {
    const clean = newCatName.trim()
    if (!clean) return
    try {
      const cat = await api.createCategory(clean)
      setCategories((c) => [...c, cat])
      setCategoryId(cat.id)
      setNewCatName('')
      notify(`Category "${cat.name}" created`)
    } catch (e) { notify(String(e), 'error') }
  }

  const pick = (item) => setPicked((m) => [...m, item])
  const unpick = (id) => setPicked((m) => m.filter((x) => x.projectId !== id))

  const save = async () => {
    if (saving) return
    setSaving(true)
    try {
      // A typed-but-not-added "+ New category…" draft becomes a real category
      // here, so finishing Create can never drop it on the floor.
      let finalCategoryId = categoryId && categoryId !== '__new__' ? categoryId : null
      if (categoryId === '__new__') {
        const clean = newCatName.trim()
        if (clean) {
          try {
            const cat = await api.createCategory(clean)
            setCategories((c) => [...c, cat])
            finalCategoryId = cat.id
          } catch (e) { notify(`Couldn't create the category: ${String(e).slice(0, 80)}`, 'error') }
        }
      }
      if (loader === 'soul' && !isEdit) {
        if (!soulVersion) throw new Error('Pick a Soul Client build first.')
        setSaveMsg('Setting up Soul Client…')
        const built = await api.installSoulClient(soulVersion)
        try {
          await api.updateSpace({ ...built, name: name.trim() || built.name, icon, color })
          if (finalCategoryId) await api.setSpaceCategory(built.id, finalCategoryId)
        } catch (e) {
          notify(`Space created, but its look couldn't be applied: ${String(e).slice(0, 80)}`, 'error')
        }
        onSpaceCreated?.(built.id)
        notify(`"${name.trim() || built.name}" is being set up`)
        close()
        return
      }
      if (loader === 'oneclient' && !isEdit) {
        const target = oneVersion || mcVersion
        if (!target) throw new Error('Pick a OneClient build first.')
        setSaveMsg(`Installing OneClient for Minecraft ${target}…`)
        const built = await api.installModpack('modrinth', 'oneclient-modpack', target)
        // The pack picks its own identity — apply the name, icon, color and
        // category the user actually chose on this step instead.
        try {
          await api.updateSpace({ ...built, name: name.trim() || built.name, icon, color })
          if (finalCategoryId) await api.setSpaceCategory(built.id, finalCategoryId)
        } catch (e) {
          notify(`Space created, but its look couldn't be applied: ${String(e).slice(0, 80)}`, 'error')
        }
        onSpaceCreated?.(built.id)
        notify(`"${name.trim() || built.name}" is being set up`)
        close()
        return
      }
      if (isEdit) {
        await api.updateSpace({ ...existing, name: name.trim(), icon, color, mcVersion, loader, loaderVersion: loader === 'vanilla' ? null : effLoaderVersion, categoryId: finalCategoryId })
        // The backend owns category membership (it re-links shared files).
        if ((existing.categoryId || null) !== finalCategoryId) {
          await api.setSpaceCategory(existing.id, finalCategoryId)
            .catch((e) => notify(`Saved, but the category didn't change: ${String(e).slice(0, 90)}`, 'error'))
        }
        onSaved()
        notify('Space updated')
        close()
        // Another version or loader needs other builds of the mods: fetch them now, not at launch.
        if ((existing.mods || []).length && (existing.mcVersion !== mcVersion || existing.loader !== loader)) {
          api.checkMods(existing.id, true)
            .then(({ summary }) => { onSaved(); if (summary) notify(summary) })
            .catch((e) => notify(String(e), 'error'))
        }
        return
      }
      setSaveMsg('Creating your Space…')
      const created = await api.createSpace({
        id: '', name: name.trim(), icon, color, mcVersion, loader,
        loaderVersion: loader === 'vanilla' ? null : effLoaderVersion,
        installedVersionId: null, mods: [], createdAt: 0, lastPlayed: null, ramGb: null,
      })
      if (finalCategoryId) {
        await api.setSpaceCategory(created.id, finalCategoryId).catch((e) => notify(`Couldn't join the category: ${String(e).slice(0, 80)}`, 'error'))
      }
      for (let i = 0; i < picked.length; i++) {
        setSaveMsg(`Adding content… ${i + 1}/${picked.length}`)
        const p = picked[i]
        try {
          await api.installContent(created.id, { source: p.source, kind: p.kind, projectId: p.projectId })
        } catch (e) {
          notify(String(e), 'error')
        }
      }
      if (picked.length > 0) notify(`Space created with ${picked.length} item${picked.length > 1 ? 's' : ''}`)
      else notify('Space created')
      onSaved()
      close()
    } catch (e) {
      notify(String(e), 'error')
      setSaving(false)
      setSaveMsg('')
    }
  }

  return (
    <div className={`modal-backdrop ${closing ? 'closing' : ''}`} onClick={saving ? undefined : close}>
      <div className={`wizard ${closing ? 'closing' : ''}`} onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={isEdit ? 'Edit Space' : 'New Space'}>
        <div className="wizard-head">
          <div className="wizard-head-text">
            <div className="wizard-title">{isEdit ? 'Edit Space' : 'New Space'}</div>
            <div className="wizard-sub">Step {step + 1} of {STEPS.length}</div>
          </div>
          <button className="icon-btn" onClick={saving ? undefined : close} disabled={saving} title={saving ? 'Working…' : 'Close (Esc)'}><IconX size={18} /></button>
        </div>

        <div className="wizard-steps">
          {STEPS.map((label, i) => (
            <div key={label} className={`wizard-step ${i === step ? 'active' : i < step ? 'done' : ''}`}>
              <span className="wizard-dot">{i < step ? <IconCheck size={11} /> : i + 1}</span>
              <span className="wizard-step-label">{label}</span>
            </div>
          ))}
        </div>

        {(offline || versionsStale) && (
          <div className="offline-note" style={{ margin: '14px 24px 0' }}>
            You're offline, so these are the versions from last time.
          </div>
        )}

        {step === 0 && tooNew && (
          <div className="offline-note" style={{ margin: '14px 24px 0' }}>
            This graphics card has no Vulkan, which Minecraft is switching to from 26.2 on. Versions up to 1.21.11 are a safer pick here.
          </div>
        )}

        <div className="wizard-body">
          {step === 0 && (
            <div className="wizard-page">
              <div className="wizard-tools">
                <div className="search-box wizard-search">
                  <IconSearch size={16} />
                  <input value={versionFilter} onChange={(e) => setVersionFilter(e.target.value)} placeholder="Search versions… try “1.21”" />
                </div>
                <Dropdown
                  value={versionKind}
                  onChange={setVersionKind}
                  options={[
                    { value: 'release', label: 'Releases' },
                    { value: 'snapshot', label: 'Snapshots' },
                    { value: 'classic', label: 'Classic' },
                    { value: 'all', label: 'Everything' },
                  ]}
                />
              </div>
              {!versions ? (
                <div className="version-list">
                  {Array.from({ length: 7 }).map((_, i) => <div key={i} className="skeleton" style={{ height: 41, borderRadius: 10 }} />)}
                </div>
              ) : filteredVersions.length > 0 ? (
                <div className="version-list">
                  {filteredVersions.map((v) => (
                    <button key={v.id + v.kind} className={`version-row ${mcVersion === v.id ? 'selected' : ''}`} onClick={() => setMcVersion(v.id)}>
                      <span className="version-row-id">{v.id}</span>
                      {installed.has(v.id) && <span className="installed-badge">installed</span>}
                      {kindOf(v) !== 'release' && <span className="version-chip-kind">{kindOf(v) === 'snapshot' ? 'snapshot' : 'classic'}</span>}
                      {mcVersion === v.id && <span className="version-row-check"><IconCheck size={15} /></span>}
                    </button>
                  ))}
                </div>
              ) : (
                <div className="wizard-none">No matches. You can type the version below.</div>
              )}
              <div className="field" style={{ marginTop: 4, marginBottom: 0 }}>
                <label className="field-label">Or type any version</label>
                <input className="input" value={versions?.some((v) => v.id === mcVersion) ? '' : mcVersion} onChange={(e) => setMcVersion(e.target.value.trim())} placeholder="e.g. 1.21.1" maxLength={40} />
              </div>
            </div>
          )}

          {step === 1 && (
            <div className="wizard-page">
              <div className="loader-grid">
                {Object.entries(LOADER_META).filter(([key]) => !(isEdit && (key === 'oneclient' || key === 'soul')) && loaderFits(key, mcVersion)).map(([key, meta]) => {
                  const Mark = LoaderMark[key] || LoaderMark.vanilla
                  return (
                    <button key={key} className={`loader-card ${loader === key ? 'selected' : ''}`} onClick={() => chooseLoader(key)} style={{ '--loader-color': LOADER_COLORS[key] || 'var(--accent)' }}>
                      <span className="loader-mark"><Mark size={28} /></span>
                      <span className="loader-card-text">
                        <span className="loader-label">{meta.label}</span>
                        <span className="loader-desc">{meta.desc}</span>
                      </span>
                    </button>
                  )
                })}
              </div>
              {loader === 'soul' && !isEdit && (
                <div className="field" style={{ marginBottom: 0 }}>
                  <label className="field-label">Soul Client for Minecraft</label>
                  {soulVersions.length > 0 ? (
                    <Dropdown
                      value={soulVersion}
                      onChange={(id) => {
                        setSoulVersion(id)
                        const entry = soulVersions.find((v) => v.id === id)
                        if (entry) setMcVersion(entry.mcVersion)
                      }}
                      options={soulVersions.map((v, i) => ({ value: v.id, label: `Minecraft ${v.mcVersion}`, hint: v.featured ? 'PvP client' : undefined }))}
                    />
                  ) : (
                    <div className="loading-line"><span className="mini-spinner" /> Checking builds…</div>
                  )}
                  <div className="field-hint">{soulVersions.find((v) => v.id === soulVersion)?.notes}</div>
                </div>
              )}
              {loader === 'oneclient' && !isEdit && (
                <div className="field" style={{ marginBottom: 0 }}>
                  <label className="field-label">OneClient for Minecraft</label>
                  {oneVersions.length > 0 ? (
                    <Dropdown
                      value={oneVersion}
                      onChange={(id) => { setOneVersion(id); setMcVersion(id) }}
                      options={oneVersions.map((v, i) => ({ value: v, label: `Minecraft ${v}`, hint: i === 0 ? 'newest' : undefined }))}
                    />
                  ) : (
                    <div className="loading-line"><span className="mini-spinner" /> Checking builds…</div>
                  )}
                  <div className="field-hint">The pack installs Fabric and its own mods for this version automatically.</div>
                </div>
              )}
              {needLoaderVer && (
                <div className="field" style={{ marginBottom: 0 }}>
                  <label className="field-label">{LOADER_META[loader]?.label} version</label>
                  {loaderBusy ? (
                    <div className="loading-line"><span className="mini-spinner" /> Checking versions…</div>
                  ) : loaderVersions.length > 0 ? (
                    <Dropdown
                      value={loaderVersion || AUTO}
                      onChange={(v) => setLoaderVersion(v === AUTO ? null : v)}
                      options={[{ value: AUTO, label: 'Always the newest', hint: 'recommended' }, ...loaderVersions.map((v) => ({ value: v, label: v }))]}
                      filter={loaderVersions.length > 10}
                      renderOption={() => { const M = LoaderMark[loader] || LoaderMark.vanilla; return <M size={20} /> }}
                      renderValue={(o) => { const M = LoaderMark[loader] || LoaderMark.vanilla; return <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}><M size={20} />{o.label}</span> }}
                    />
                  ) : (
                    <>
                      <input className="input" value={manualLoader} onChange={(e) => setManualLoader(e.target.value.trim())} placeholder={loaderFailed ? 'No connection. Leave empty for the newest' : `No ${LOADER_META[loader]?.label} for ${mcVersion}`} maxLength={40} />
                    </>
                  )}
                </div>
              )}
            </div>
          )}

          {step === 2 && (
            <div className="wizard-page">
              <div className="wizard-hint">Optional. You can add more any time by editing the Space.</div>
              {!isEdit && picked.length > 0 && (
                <div className="picked-mods">
                  {picked.map((m) => (
                    <span key={m.projectId} className="picked-chip">
                      {m.iconUrl && <img src={m.iconUrl} alt="" />} {m.title}
                      <button onClick={() => unpick(m.projectId)} title="Remove"><IconX size={12} /></button>
                    </span>
                  ))}
                </div>
              )}
              <ModsBrowser
                mcVersion={mcVersion}
                loader={loader === 'oneclient' || loader === 'soul' ? 'fabric' : loader}
                spacesModList={isEdit ? existing.mods : picked}
                onPick={pick}
                onUnpick={unpick}
                directSpaceId={isEdit ? existing.id : null}
                onDirectChange={onSaved}
                onSpaceCreated={onSpaceCreated}
                notify={notify}
              />
            </div>
          )}

          {step === 3 && (
            <div className="wizard-page wizard-name-page">
              <div className="field">
                <label className="field-label">Space name</label>
                <input
                  className="input" value={name} onChange={(e) => setName(e.target.value)}
                  placeholder="e.g. My Cool World" maxLength={32}
                  onKeyDown={(e) => { if (e.key === 'Enter' && canNext) save() }}
                />
              </div>
              <div className="field">
                <label className="field-label">Category <span className="field-optional">(optional)</span></label>
                <Dropdown
                  value={categoryId || 'none'}
                  onChange={(v) => { setCategoryId(v === 'none' ? null : v); if (v !== '__new__') setNewCatName('') }}
                  options={[
                    { value: 'none', label: 'No category' },
                    ...categories.map((c) => ({ value: c.id, label: c.name })),
                    { value: '__new__', label: '+ New category…' },
                  ]}
                />
                {categoryId === '__new__' && (
                  <div className="wizard-newcat">
                    <input className="input" value={newCatName} onChange={(e) => setNewCatName(e.target.value)} placeholder="New category name…" maxLength={32} autoFocus onKeyDown={(e) => { if (e.key === 'Enter' && !saving) createCategoryInline() }} />
                    <button className="btn btn-secondary btn-small" onClick={createCategoryInline} disabled={!newCatName.trim()}><IconPlus size={14} /> Add</button>
                  </div>
                )}
              </div>
              <div className="field">
                <label className="field-label">Icon</label>
                <div className="spaceicon-grid">
                  {SPACE_ICONS.map((i) => (
                    <button key={i.id} className={`spaceicon-btn ${icon === i.id ? 'selected' : ''}`} onClick={() => setIcon(i.id)} title={i.label}>
                      <SpaceIcon name={i.id} size={24} />
                    </button>
                  ))}
                </div>
              </div>
              <div className="field" style={{ marginBottom: 0 }}>
                <label className="field-label">Color</label>
                <div className="color-row">
                  {SPACE_COLORS.map((c) => (
                    <button key={c} className={`color-dot ${color === c ? 'selected' : ''}`} style={{ background: c }} onClick={() => setColor(c)} aria-label={`Accent color ${c}`} />
                  ))}
                </div>
                              </div>
              <div className="wizard-preview" style={{ '--space-color': color }}>
                <div className="space-icon"><SpaceIcon name={icon} size={30} /></div>
                <div className="wizard-preview-text">
                  <div className="preview-name">{name.trim() || 'My Space'}</div>
                  <div className="preview-sub">
                    {LOADER_META[loader]?.label}{effLoaderVersion ? ` ${effLoaderVersion}` : ''} · {mcVersion || '…'}
                    {categoryId && categoryId !== '__new__' && <> · <IconLayers size={11} /> {categories.find((c) => c.id === categoryId)?.name}</>}
                  </div>
                </div>
              </div>
            </div>
          )}
        </div>

        <div className="wizard-footer">
          {step > 0
            ? <button className="btn btn-ghost" onClick={() => setStep(step - 1)} disabled={saving}>Back</button>
            : <span className="wizard-foot-hint">{stepHint[step]}</span>}
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            {saving && saveMsg && <span className="save-msg"><span className="mini-spinner" /> {saveMsg}</span>}
            {!saving && stepHint[step] && step > 0 && <span className="wizard-foot-hint">{stepHint[step]}</span>}
            {step < STEPS.length - 1
              ? <button className="btn btn-primary" onClick={() => canNext && setStep(step + 1)} disabled={!canNext || saving}>Next</button>
              : <button className="btn btn-primary" onClick={save} disabled={!canNext || saving}>{saving ? 'Working…' : isEdit ? 'Save changes' : 'Create Space'}</button>}
          </div>
        </div>
      </div>
    </div>
  )
}

// Numeric compare for Minecraft ids: 26.1.2 > 1.21.11 > 1.21.2.
function compareVersions(a, b) {
  const pa = String(a).split('.').map((x) => parseInt(x, 10) || 0)
  const pb = String(b).split('.').map((x) => parseInt(x, 10) || 0)
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] || 0) - (pb[i] || 0)
    if (d !== 0) return d
  }
  return 0
}
