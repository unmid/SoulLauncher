# Builds the Soul Client releases from the curated mod list.
#
#   * client/soul-client/Soul-Client-<mc>.mrpack       -> manual import (Library -> Import)
#   * client/version-<mc>/soul-client-<mc>.mrpack      -> what the launcher's Soul Client card
#                                                         installs (also bundled into setup.exe)
#   * client/versions.json                             -> the list the launcher reads
#
# Public mods are pinned to the exact files OneClient resolved for each
# Minecraft version (same builds, same hashes). Curated mods OneClient no
# longer ships are resolved from Modrinth directly. The custom Soul mods
# (soul-ui + soul-hud) ride along in overrides/mods.
#
# Build the custom mods first (JDK 25 + Gradle 9):
#   foreach ($v in @('1.21.1','1.21.10','1.21.11','26.1.2')) {
#     gradle build -Pmcver=$v --project-dir client/soul-mods/soul-ui
#     gradle build -Pmcver=$v --project-dir client/soul-mods/soul-hud
#   }
#
# Refresh OneClient's lists: drop the newest oneclient-<mc>-fabric.mrpack files
# from https://modrinth.com/modpack/oneclient-modpack into "client/oneclient modpack".
#
# Run:  powershell -ExecutionPolicy Bypass -File client/soul-client/build-soul-client.ps1

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$SoulVersion = '1.1.0'
$LoaderVersion = '0.19.5'
# OpenGL versions only: Minecraft 26.x renders with Vulkan, which many PCs can't run.
$McVersions = @('1.20.1', '1.21.1', '1.21.10', '1.21.11')

# JSON must be written without a BOM: the launcher's serde parser rejects it.
function Write-JsonFile([string]$Path, $Value, [int]$Depth = 12) {
  $json = $Value | ConvertTo-Json -Depth $Depth
  [System.IO.File]::WriteAllText($Path, $json, (New-Object System.Text.UTF8Encoding($false)))
}

$ClientDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Repo = Split-Path -Parent $ClientDir
$OneClientDir = Join-Path $Repo 'oneclient modpack'
$Tmp = Join-Path $env:TEMP ('soul-client-build-' + [guid]::NewGuid().ToString('N'))
$Now = Get-Date -Format 'yyyy-MM-dd'

# Curated FPS + quality-of-life set. `ids` lists every Modrinth project id the
# mod has been published under. `lib` = dependency only (not counted/shown).
$Mods = @(
  # performance core
  @{ ids = @('AANobbMI'); title = 'Sodium' },
  @{ ids = @('gvQqBUqZ'); title = 'Lithium' },
  @{ ids = @('uXXizFIs'); title = 'FerriteCore' },
  @{ ids = @('nmDcB62a', 'TjSm1wrD'); title = 'ModernFix' },
  @{ ids = @('NNAgCjsB'); title = 'Entity Culling' },
  @{ ids = @('5ZwdcRci'); title = 'ImmediatelyFast' },
  @{ ids = @('g96Z4WVZ'); title = 'BadOptimizations' },
  @{ ids = @('LQ3K71Q1'); title = 'Dynamic FPS' },
  @{ ids = @('Ps1zyz6x'); title = 'ScalableLux' },
  @{ ids = @('RSeLon5O'); title = 'Particle Core' },
  @{ ids = @('alhWWxax'); title = 'Cull Fewer Leaves' },
  @{ ids = @('7MoE34WK'); title = 'Gnetum' },
  @{ ids = @('p8RJPJIC'); title = 'Ixeris' },
  # stability
  @{ ids = @('QwxR6Gcd'); title = 'Debugify' },
  @{ ids = @('yM94ont6'); title = 'Not Enough Crashes' },
  @{ ids = @('QdG47OkI'); title = 'Model Gap Fix' },
  # visuals + quality of life
  @{ ids = @('YL57xq9U'); title = 'Iris Shaders' },
  @{ ids = @('PtjYWJkn'); title = 'Sodium Extra' },
  @{ ids = @('w7ThoJFB'); title = 'Zoomify' },
  @{ ids = @('yBW8D80W'); title = 'LambDynamicLights' },
  @{ ids = @('1IjD5062'); title = 'Continuity' },
  @{ ids = @('4I1XuqiY'); title = 'Entity Model Features' },
  @{ ids = @('BVzZfTc1'); title = 'Entity Texture Features' },
  @{ ids = @('x1hIzbuY'); title = 'FastQuit' },
  @{ ids = @('EsAfCjCV'); title = 'AppleSkin' },
  @{ ids = @('mOgUt4GM'); title = 'Mod Menu' },
  # libraries the mods above require (Zoomify needs Kotlin; Particle Core needs Fzzy Config)
  @{ ids = @('P7dR8mSH'); title = 'Fabric API'; lib = $true },
  @{ ids = @('Ha28R6CL'); title = 'Fabric Language Kotlin'; lib = $true },
  @{ ids = @('hYykXjDp'); title = 'Fzzy Config'; lib = $true },
  @{ ids = @('9s6osm5g'); title = 'Cloth Config API'; lib = $true },
  @{ ids = @('1eAoo2KR'); title = 'YetAnotherConfigLib'; lib = $true }
)

# OneClient's resolved list for $mc, or $null when OneClient doesn't cover it
# (then every mod is resolved from Modrinth directly).
function Get-OneClientIndex([string]$mc) {
  $file = Get-ChildItem $OneClientDir -Filter "oneclient-$mc-fabric.mrpack" | Select-Object -First 1
  if (-not $file) { return $null }
  $stage = Join-Path $Tmp ('oc-' + ($mc -replace '[^\w]', '_'))
  New-Item -ItemType Directory -Force -Path $stage | Out-Null
  $zip = [System.IO.Compression.ZipFile]::OpenRead($file.FullName)
  try {
    $entry = $zip.GetEntry('modrinth.index.json')
    $reader = New-Object System.IO.StreamReader($entry.Open())
    try { return $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
  } finally { $zip.Dispose() }
}

function Get-ModrinthFile([string]$projectId, [string]$mc) {
  $gv = [uri]::EscapeDataString("[""$mc""]")
  $ld = [uri]::EscapeDataString('["fabric"]')
  $url = "https://api.modrinth.com/v2/project/$projectId/version?game_versions=$gv&loaders=$ld"
  $versions = Invoke-RestMethod -Uri $url -Headers @{ 'User-Agent' = 'soul-client-build' }
  $v = @($versions | Where-Object { $_.version_type -eq 'release' }) + @($versions) | Select-Object -First 1
  if (-not $v) { return $null }
  $f = @($v.files | Where-Object { $_.primary }) + @($v.files) | Select-Object -First 1
  return [ordered]@{
    path = "mods/$($f.filename)"
    hashes = [ordered]@{ sha1 = $f.hashes.sha1; sha512 = $f.hashes.sha512 }
    env = [ordered]@{ client = 'required'; server = 'optional' }
    downloads = @($f.url)
    fileSize = $f.size
  }
}

# ---- "one below latest" loader rule --------------------------------------
# Every mod must accept $LoaderVersion. Jars are read straight from their
# fabric.mod.json; a build that needs a newer loader is swapped for the
# newest older build of the same mod that accepts ours.
$JarCache = Join-Path $ClientDir '.jar-cache'
New-Item -ItemType Directory -Force -Path $JarCache | Out-Null

function Get-LoaderNeed($file) {
  $jar = Join-Path $JarCache ($file.hashes.sha1 + '.jar')
  if (-not (Test-Path $jar)) {
    Invoke-WebRequest -Uri ([string]$file.downloads[0]) -OutFile $jar -UseBasicParsing -Headers @{ 'User-Agent' = 'soul-client-build' }
  }
  $zip = [System.IO.Compression.ZipFile]::OpenRead($jar)
  try {
    $entry = $zip.GetEntry('fabric.mod.json')
    if (-not $entry) { return $null }
    $reader = New-Object System.IO.StreamReader($entry.Open())
    try { $fmj = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
  } finally { $zip.Dispose() }
  if ($fmj.depends -and $fmj.depends.fabricloader) { return [string]$fmj.depends.fabricloader }
  return $null
}

function Test-LoaderOk([string]$need) {
  if (-not $need) { return $true }
  # Only lower bounds matter for "too new" (">=0.20.1", ">0.19", "^0.20.0").
  if ($need -match '^\s*(>=|\^|~|>)?\s*(\d+)\.(\d+)(?:\.(\d+))?') {
    $want = [version]("{0}.{1}.{2}" -f $Matches[2], $Matches[3], $(if ($Matches[4]) { $Matches[4] } else { 0 }))
    return ([version]$LoaderVersion) -ge $want
  }
  return $true
}

function Get-LoaderSafeFile($file, [string]$mc) {
  if (Test-LoaderOk (Get-LoaderNeed $file)) { return $file }
  if ([string]$file.downloads[0] -notmatch '/data/([^/]+)/') { throw "Can't downgrade $($file.path)" }
  $projectId = $Matches[1]
  $gv = [uri]::EscapeDataString("[""$mc""]")
  $ld = [uri]::EscapeDataString('["fabric"]')
  $versions = Invoke-RestMethod -Headers @{ 'User-Agent' = 'soul-client-build' } `
    -Uri "https://api.modrinth.com/v2/project/$projectId/version?game_versions=$gv&loaders=$ld"
  foreach ($v in @($versions | Sort-Object date_published -Descending)) {
    $f = @($v.files | Where-Object { $_.primary }) + @($v.files) | Select-Object -First 1
    $candidate = [ordered]@{
      path = "mods/$($f.filename)"
      hashes = [ordered]@{ sha1 = $f.hashes.sha1; sha512 = $f.hashes.sha512 }
      env = [ordered]@{ client = 'required'; server = 'optional' }
      downloads = @($f.url)
      fileSize = $f.size
    }
    if (Test-LoaderOk (Get-LoaderNeed $candidate)) {
      Write-Host "  ~ $($file.path) needs a newer Fabric Loader; using $($f.filename)"
      return $candidate
    }
  }
  throw "No build of $($file.path) for $mc accepts Fabric Loader $LoaderVersion"
}

function Get-SoulModJars([string]$mc) {
  $jars = @()
  foreach ($mod in @('soul-ui', 'soul-hud')) {
    $dir = Join-Path $Repo "soul-mods\$mod\build\$mc\libs"
    $jar = Get-ChildItem $dir -Filter "$mod-*-$mc.jar" -ErrorAction SilentlyContinue |
      Where-Object { $_.Name -notmatch 'sources|dev' } |
      Sort-Object LastWriteTime -Descending |
      Select-Object -First 1
    if (-not $jar) { throw "Missing $mod for $mc - build client/soul-mods/$mod with -Pmcver=$mc first." }
    $jars += $jar
  }
  return $jars
}

# Starting options: uncapped-ish FPS, no vsync, sane distances.
$OptionsTxt = @'
renderDistance:12
simulationDistance:8
maxFps:260
enableVsync:false
pauseOnLostFocus:true
graphicsMode:1
'@

$Versions = @()
foreach ($mc in $McVersions) {
  $slug = $mc -replace '[^\w]', '-'
  $index = Get-OneClientIndex $mc
  $SoulModJars = @(Get-SoulModJars $mc)

  # Pick our curated projects out of OneClient's resolved list.
  $files = @()
  $have = @{}
  $sourceFiles = if ($index) { @($index.files) } else { @() }
  foreach ($f in $sourceFiles) {
    $url = [string]$f.downloads[0]
    if ($url -notmatch '/data/([^/]+)/') { continue }
    $projectId = $Matches[1]
    foreach ($m in $Mods) {
      if ($m.ids -contains $projectId -and -not $have.ContainsKey($m.title)) {
        $files += $f
        $have[$m.title] = $true
      }
    }
  }
  foreach ($m in $Mods) {
    if ($have.ContainsKey($m.title)) { continue }
    # Not in OneClient's list for this version: take the newest stable build
    # straight from Modrinth (each mod's own first project id).
    $extra = Get-ModrinthFile $m.ids[0] $mc
    if ($extra) {
      $files += $extra
      $have[$m.title] = $true
      Write-Host "  + $($m.title) from Modrinth"
    }
  }
  $files = @($files | ForEach-Object { Get-LoaderSafeFile $_ $mc })
  foreach ($lib in @('Fabric API', 'Fabric Language Kotlin', 'Sodium')) {
    if (-not $have.ContainsKey($lib)) { throw "$lib missing for $mc - the pack would not start." }
  }
  $shown = @($Mods | Where-Object { -not $_.lib -and $have.ContainsKey($_.title) })
  $missing = @($Mods | Where-Object { -not $have.ContainsKey($_.title) } | ForEach-Object { $_.title })
  Write-Host "$mc : $($shown.Count) mods + $($files.Count - $shown.Count) libraries$(if ($missing) { '  (not available: ' + ($missing -join ', ') + ')' })"

  # --- .mrpack ---
  $packStage = Join-Path $Tmp ('mrpack-' + $slug)
  $overrideDir = Join-Path $packStage 'overrides'
  New-Item -ItemType Directory -Force -Path (Join-Path $overrideDir 'mods') | Out-Null
  [System.IO.File]::WriteAllText((Join-Path $overrideDir 'options.txt'), $OptionsTxt.Replace("`r`n", "`n"))
  foreach ($jar in $SoulModJars) {
    Copy-Item $jar.FullName (Join-Path $overrideDir ('mods\' + $jar.Name)) -Force
  }
  $mrIndex = [ordered]@{
    formatVersion = 1
    game = 'minecraft'
    versionId = "$SoulVersion+$slug"
    name = "Soul Client $mc"
    summary = "Soul Client $SoulVersion - $($shown.Count) performance and quality-of-life mods plus the Soul UI and HUD."
    files = $files
    dependencies = [ordered]@{ minecraft = $mc; 'fabric-loader' = $LoaderVersion }
  }
  Write-JsonFile (Join-Path $packStage 'modrinth.index.json') $mrIndex 12
  $mrOut = Join-Path $ClientDir ("Soul-Client-$mc.mrpack")
  if (Test-Path $mrOut) { Remove-Item $mrOut -Force }
  [System.IO.Compression.ZipFile]::CreateFromDirectory($packStage, $mrOut, [System.IO.Compression.CompressionLevel]::Optimal, $false)

  $versionDir = Join-Path $Repo ("version-$mc")
  New-Item -ItemType Directory -Force -Path $versionDir | Out-Null
  Get-ChildItem $versionDir -Filter 'soul-client-*' | Remove-Item -Force
  $packName = "soul-client-$slug.mrpack"
  Copy-Item $mrOut (Join-Path $versionDir $packName) -Force
  Write-Host "  -> client/version-$mc/$packName"

  $Versions += [pscustomobject]@{
    id = $mc; name = "Soul Client $mc"; mcVersion = $mc; loaderVersion = $LoaderVersion
    zip = "client/version-$mc/$packName"
    modCount = $shown.Count + $SoulModJars.Count
    released = $Now
    notes = "$($shown.Count) performance and quality-of-life mods, the minimal Soul UI and draggable HUD modules."
  }
}

# 1.8.9 is built by build-soul-189.py; keep its entry, first in the list.
$Pvp = @((Get-Content (Join-Path $Repo 'versions.json') -Raw -Encoding UTF8 | ConvertFrom-Json).versions | Where-Object { $_.id -eq '1.8.9' })
Write-JsonFile (Join-Path $Repo 'versions.json') ([ordered]@{ versions = @($Pvp) + $Versions }) 4
Write-Host 'Wrote client/versions.json'
Remove-Item $Tmp -Recurse -Force -ErrorAction SilentlyContinue
Write-Host 'Done.'
