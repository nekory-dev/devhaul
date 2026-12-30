# Installs devhaul for the current user on Windows, or updates it. No administrator rights needed.
#   irm https://raw.githubusercontent.com/nekory-dev/devhaul/main/install.ps1 | iex
#
# 1. Downloads the latest release and compares its SHA-256
# 2. Starts the new version once, and only then replaces the old one
# 3. Adds the folder to the PATH of the current user
#
# Settings (environment variables):
#   DEVHAUL_INSTALL_DIR     where to install (default: %LOCALAPPDATA%\Programs\devhaul)
#   DEVHAUL_NO_MODIFY_PATH  set to 1 to leave the PATH alone
#   DEVHAUL_DOWNLOAD_URL    where to download from (for tests)

& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'

    if (-not [Environment]::Is64BitOperatingSystem) { throw 'devhaul needs 64-bit Windows.' }
    $url = if ($env:DEVHAUL_DOWNLOAD_URL) { $env:DEVHAUL_DOWNLOAD_URL } else { 'https://github.com/nekory-dev/devhaul/releases/latest/download' }
    $target = if ($env:DEVHAUL_INSTALL_DIR) { $env:DEVHAUL_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA 'Programs\devhaul' }
    $target = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($target).TrimEnd('\')
    $exe = Join-Path $target 'devhaul.exe'

    # A folder with other contents is not ours to change
    if ((Test-Path -LiteralPath $target) -and -not (Test-Path -LiteralPath $exe) -and (Get-ChildItem -LiteralPath $target -Force | Select-Object -First 1)) {
        throw "$target exists and is not a devhaul installation. Set DEVHAUL_INSTALL_DIR to another folder."
    }

    # Next to the target, so that replacing is a rename on the same drive
    $parent = Split-Path $target
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    $work = Join-Path $parent ('.devhaul-install-' + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $work | Out-Null
    $keep = $false
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $web = New-Object Net.WebClient
        $sums = Join-Path $work 'SHA256SUMS'
        $web.DownloadFile("$url/SHA256SUMS", $sums)
        $line = @(Get-Content -LiteralPath $sums | Where-Object { $_ -match '^[0-9a-f]{64} [ *]devhaul-[0-9.]+-windows-x64\.zip$' })
        if ($line.Count -ne 1) { throw 'The latest release has no file for Windows.' }
        $hash = $line[0].Substring(0, 64)
        $name = $line[0].Substring(66)

        Write-Host "Downloading $name"
        $zip = Join-Path $work $name
        $web.DownloadFile("$url/$name", $zip)
        if ((Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash -ne $hash) { throw 'The download is damaged: its SHA-256 does not match. Nothing was changed. Please try again.' }

        Expand-Archive -LiteralPath $zip -DestinationPath (Join-Path $work 'new')
        $new = Join-Path $work 'new\devhaul'
        $version = & (Join-Path $new 'devhaul.exe') --version
        if ($LASTEXITCODE -ne 0) { throw 'The new version does not start on this computer. Nothing was changed.' }

        # Replaces only what the package contains. Other files in the folder stay
        New-Item -ItemType Directory -Force -Path $target | Out-Null
        $old = Join-Path $work 'old'
        New-Item -ItemType Directory -Path $old | Out-Null
        $names = @(Get-ChildItem -LiteralPath $new -Force | ForEach-Object { $_.Name })
        # A rename moves a folder completely or not at all. Move-Item can stop halfway when a file is in use
        $rename = { param($from, $to) if (Test-Path -LiteralPath $from -PathType Container) { [IO.Directory]::Move($from, $to) } else { [IO.File]::Move($from, $to) } }
        $placed = @()
        $saved = @()
        try {
            foreach ($item in $names) {
                $current = Join-Path $target $item
                if (Test-Path -LiteralPath $current) {
                    & $rename $current (Join-Path $old $item)
                    $saved += $item
                }
                & $rename (Join-Path $new $item) $current
                $placed += $item
            }
        } catch {
            $reason = $_.Exception.GetBaseException().Message
            try {
                foreach ($item in $placed) { & $rename (Join-Path $target $item) (Join-Path $new $item) }
                foreach ($item in $saved) { & $rename (Join-Path $old $item) (Join-Path $target $item) }
            } catch {
                $keep = $true
                throw "Could not put the old version back. It is in $old. ($reason)"
            }
            throw "Could not replace the old version, so it was left as it is. Close devhaul if it is running, and try again. ($reason)"
        }
    } finally {
        if (-not $keep) { Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue }
    }

    if ($env:DEVHAUL_NO_MODIFY_PATH -ne '1') {
        # Read and written without expanding, so that entries such as %USERPROFILE%\bin stay as they are
        $key = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Environment')
        try {
            $path = [string]$key.GetValue('Path', '', 'DoNotExpandEnvironmentNames')
            $entries = $path -split ';' | Where-Object { $_ } | ForEach-Object { [Environment]::ExpandEnvironmentVariables($_).TrimEnd('\') }
            if ($entries -notcontains $target) {
                $key.SetValue('Path', (@($path.TrimEnd(';'), $target) | Where-Object { $_ }) -join ';', 'ExpandString')
                # Tells running programs that the environment changed, so that new windows see it
                [Environment]::SetEnvironmentVariable('DEVHAUL_PATH_CHANGED', '1', 'User')
                [Environment]::SetEnvironmentVariable('DEVHAUL_PATH_CHANGED', $null, 'User')
            }
        } finally {
            $key.Close()
        }
        if (($env:Path -split ';' | ForEach-Object { $_.TrimEnd('\') }) -notcontains $target) { $env:Path = $env:Path.TrimEnd(';') + ";$target" }
    }

    Write-Host "Installed $version"
    Write-Host "  in $target"
    if (-not (Get-Command git -ErrorAction SilentlyContinue)) { Write-Host 'devhaul needs Git, which was not found: https://git-scm.com' }
    if ((Get-Command devhaul -ErrorAction SilentlyContinue).Source -ne $exe) { Write-Host "Run it: $exe" } else { Write-Host 'Run it: devhaul check' }
}
