$ErrorActionPreference = 'Stop'
$pointer = [IntPtr]::Zero
try {
    $secureKey = Read-Host 'Inserisci la tua chiave Gemini API' -AsSecureString
    if ($secureKey.Length -eq 0) { throw 'Chiave API vuota.' }
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
    $env:GEMINI_API_KEY = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $python = Get-Command py -ErrorAction SilentlyContinue
    if (-not $python) { $python = Get-Command python -ErrorAction SilentlyContinue }
    if (-not $python) { throw 'Python 3 non è installato o non è disponibile nel PATH.' }
    & $python.Source (Join-Path $PSScriptRoot 'margine_server.py')
}
finally {
    Remove-Item Env:GEMINI_API_KEY -ErrorAction SilentlyContinue
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
