$ErrorActionPreference = 'Stop'
$keyFile = Join-Path $PSScriptRoot '.margine-api-key'
$pointer = [IntPtr]::Zero
try {
    if (Test-Path -LiteralPath $keyFile) {
        $env:GEMINI_API_KEY = (Get-Content -Raw -LiteralPath $keyFile).Trim()
    } else {
        $secureKey = Read-Host 'Inserisci la tua chiave Gemini API' -AsSecureString
        $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
        $env:GEMINI_API_KEY = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    }
    if (-not $env:GEMINI_API_KEY) { throw 'Chiave API vuota.' }
    $python = Get-Command py -ErrorAction SilentlyContinue
    if (-not $python) { $python = Get-Command python -ErrorAction SilentlyContinue }
    if (-not $python) { throw 'Python 3 non è installato o non è disponibile nel PATH.' }
    & $python.Source (Join-Path $PSScriptRoot 'margine_server.py')
}
finally {
    Remove-Item Env:GEMINI_API_KEY -ErrorAction SilentlyContinue
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
