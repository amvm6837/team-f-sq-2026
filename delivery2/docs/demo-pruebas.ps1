<#
  Demo de Delivery 2: corre unos pocos tests REALES de las suites (no son copias) y muestra
  el veredicto y lo que vio el oraculo. No reemplaza a ../run-tests.ps1 (las 6 suites completas).

    pwsh ./docs/demo-pruebas.ps1 limites    # D3 y D4: nombre de 255 / 256 caracteres (K1)
    pwsh ./docs/demo-pruebas.ps1 romper     # D3 con la columna reducida a 200 (E1.2): debe ponerse en rojo
    pwsh ./docs/demo-pruebas.ps1 correo     # M1 y M6: invitacion por correo y SMTP que falla (K3)
    pwsh ./docs/demo-pruebas.ps1 contrato   # contrato del cliente JS, sin Keycloak (K2)
    pwsh ./docs/demo-pruebas.ps1 flujo      # B2: login por IdP con dominio ajeno, en navegador (K4)
    pwsh ./docs/demo-pruebas.ps1 todo

  Requisito: Docker Desktop encendido y el entorno preparado (../README.md, "Primera vez").
  Salida: results/demo/<fecha>-<ejemplo>/
  Exit 0 = los veredictos son los esperados (un FAIL esperado es un hallazgo H-#); 1 = alguno no lo es.
#>
param(
  [Parameter(Mandatory)][ValidateSet("limites", "romper", "correo", "contrato", "flujo", "todo")][string]$Ejemplo
)
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Set-Location (Split-Path $PSScriptRoot -Parent)

# Esperado = veredicto de la corrida de referencia (results/runner-final-REQ12.txt); en "romper", el de E1.2.
$ejemplos = [ordered]@{
  limites  = @{ Test = "S1KeycloakPostgresTest#d3+d4"; Exp = "";     Esperado = [ordered]@{ D3 = "PASS"; D4 = "FAIL" } }
  romper   = @{ Test = "S1KeycloakPostgresTest#d3";    Exp = "E1.2"; Esperado = [ordered]@{ D3 = "FAIL" } }
  correo   = @{ Test = "S3KeycloakSmtpTest#m1+m6*";    Exp = "";     Esperado = [ordered]@{ M1 = "PASS"; M6 = "PASS" } }
  contrato = @{ Test = "";                             Exp = "";     Esperado = [ordered]@{ C1 = "PASS"; C5 = "PASS"; "C-T" = "FAIL" } }
  flujo    = @{ Test = "FlujosTest#b2";                Exp = "";     Esperado = [ordered]@{ B2 = "PASS" } }
}
$lista = if ($Ejemplo -eq "todo") { @($ejemplos.Keys) } else { @($Ejemplo) }
$mal = 0

foreach ($e in $lista) {
  $x = $ejemplos[$e]
  $run = "$(Get-Date -Format 'yyyyMMdd-HHmmss')-$e"
  $sub = if ($x.Exp) { "$run-$($x.Exp)" } else { $run }
  $dir = "results/demo/$sub"
  New-Item -ItemType Directory -Force $dir | Out-Null
  Write-Host "`n=== $e  (creando el entorno y ejecutando...)" -ForegroundColor Cyan

  if ($e -eq "contrato") {
    $cmd = "cd apps/admin-ui && node_modules/.bin/vitest run --config /workspace/delivery2/contracts/consumer/vitest.config.mjs --reporter=junit --outputFile.junit=/workspace/delivery2/$dir/junit.xml"
    docker compose --profile contract run --rm --entrypoint bash -e CONTRACT=/workspace/delivery2/contracts/organizations-api.json ui-contract -c $cmd *> "$dir/salida.log"
    $xmls = @("$dir/junit.xml")
  } else {
    $mvn = @("mvn", "-B", "test", "-Dtest=$($x.Test)", "-Dsuite=demo", "-Drun.id=$run", "-Dsurefire.reports=/workspace/delivery2/$dir/surefire")
    if ($x.Exp) { $mvn += "-Dexperiment=$($x.Exp)" }
    docker compose run --rm it @mvn *> "$dir/salida.log"
    $xmls = @(Get-ChildItem "$dir/surefire/TEST-*.xml" -ErrorAction SilentlyContinue | ForEach-Object FullName)
  }

  # Veredictos: salen del reporte JUnit, no del exit code.
  $vistos = @{}
  foreach ($f in $xmls) {
    if (-not (Test-Path $f)) { continue }
    [xml]$doc = Get-Content $f -Raw -Encoding UTF8
    foreach ($tc in $doc.SelectNodes("//testcase")) {
      $v = if ($tc.SelectSingleNode("failure")) { "FAIL" } elseif ($tc.SelectSingleNode("error|skipped")) { "ERROR" } else { "PASS" }
      $n = ($tc.GetAttribute("name") -split ' > ')[-1].Trim()
      Write-Host "$v  $n" -ForegroundColor $(if ($v -eq "PASS") { "Green" } else { "Red" })
      $id = ($n -split '[\s\[]')[0]
      if (-not $vistos[$id] -or $v -ne "PASS") { $vistos[$id] = $v }   # con variantes, manda la peor
    }
  }
  Get-ChildItem "$dir/*-observado.txt" -ErrorAction SilentlyContinue | Get-Content -Encoding UTF8 |
    ForEach-Object { $l = $_ -replace '^\S+ ', '  oraculo: '; if ($l.Length -gt 330) { $l.Substring(0, 330) + "..." } else { $l } }

  foreach ($id in $x.Esperado.Keys) {
    $ok = $vistos[$id] -eq $x.Esperado[$id]
    if (-not $ok) { $mal++ }
    Write-Host "  $id esperado=$($x.Esperado[$id]) obtenido=$($vistos[$id]) -> $(if ($ok) { 'como se esperaba' } else { 'DISTINTO' })"
  }
  Write-Host "  evidencia: $dir"
}
exit $(if ($mal) { 1 } else { 0 })
