<#
.SYNOPSIS
  REQ-11 - Un comando por suite de Delivery 2 (verificacion de integracion). Cada suite crea su
  entorno efimero (Testcontainers), ejecuta y lo destruye, y reporta un veredicto por test:
  PASS | FAIL | ERROR <ID> <descripcion>.

.DESCRIPTION
  Copia adaptada de ../delivery1/run-tests.ps1 (que no se edita). Suites:
    s1            -> it (Maven, @Tag s1)      Keycloak <-> PostgreSQL (D#)        veredicto: XML de Surefire
    s3            -> it (@Tag s3)             Keycloak <-> SMTP/Mailpit (M#)       XML de Surefire
    s4            -> it (@Tag s4)             Keycloak <-> IdP OIDC (I#)           XML de Surefire
    s2-proveedor  -> it (@Tag s2)             contrato K2, lado proveedor (C#, A#) XML de Surefire
    s2-consumidor -> ui-contract (vitest)     contrato K2, lado consumidor (C#, A#, C-T) JUnit de vitest
    flujos        -> it (@Tag flujos)         flujos de negocio (B#)               XML de Surefire

  Reglas (las de D1: sin heuristicas, sin "|| true", sin echo como sustituto):
    - El veredicto sale de los reportes reales (Surefire / JUnit de vitest). Un test omitido es ERROR.
    - Cada test debe empezar por un ID (unico dentro de su suite) de la tabla de REQ-04 (evidence/diseno-casos-REQ-04.md) o una
      variante suya (C1b, D14[reset_peer], C-T.fix...). Sin ID o con ID desconocido -> ERROR.
    - Un FAIL que corresponde a un hallazgo confirmado sigue siendo FAIL; solo se anota [H-#].
    - Suite PASS solo si su proceso termino con 0, hay veredictos y ninguno es FAIL/ERROR. Suite ERROR si
      no produjo veredictos, si el proceso fallo sin FAIL que lo explique o si dejo contenedores vivos.
    - Sin Docker -> ERROR en todas las suites pedidas.
    - Exit: 0 = todo PASS; 1 = hay FAIL; 2 = hay ERROR (ERROR tiene prioridad).

  Salida: results/<yyyyMMdd-HHmmss>/<suite>/ (mvn.log o vitest.log, reportes, logs de contenedores,
  capturas y trazas de Playwright, veredictos.txt) y results/<yyyyMMdd-HHmmss>/resumen.txt.
  results/latest/ es una copia de la ultima corrida.

.PARAMETER Suite
  todas (por defecto) | s1 | s3 | s4 | s2-proveedor | s2-consumidor | flujos. Varias: -Suite s1,s3

.PARAMETER Experiment
  Experimento "romper a proposito" (E1.2, E3.2, E4.1, E5.1...). Se pasa como -Dexperiment a las suites
  Java (todas, o solo a -ExperimentSuite si se indica).

.EXAMPLE
  cd delivery2; pwsh ./run-tests.ps1
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Suite s3 -Experiment E3.2
#>
[CmdletBinding()]
param(
  [string[]]$Suite = @("todas"),
  [string]$Experiment = "",
  [string]$ExperimentSuite = ""
)

$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$here = $PSScriptRoot
Set-Location $here
$order = @("s1", "s3", "s4", "s2-proveedor", "s2-consumidor", "flujos")
# Acepta -Suite s1,s3 tambien con "powershell -File" (que entrega "s1,s3" como un solo texto).
$Suite = @($Suite | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$unknown = @($Suite | Where-Object { $_ -ne "todas" -and $order -notcontains $_ })
if ($unknown.Count -gt 0) {
  Write-Host "Suite desconocida: $($unknown -join ', '). Validas: todas, $($order -join ', ')" -ForegroundColor Magenta
  exit 2
}
if ($Suite -contains "todas") { $Suite = $order } else { $Suite = @($order | Where-Object { $Suite -contains $_ }) }
$javaTag = @{ "s1" = "s1"; "s3" = "s3"; "s4" = "s4"; "s2-proveedor" = "s2"; "flujos" = "flujos" }

$runId = Get-Date -Format "yyyyMMdd-HHmmss"
$runDir = Join-Path $here "results\$runId"
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$label = "org.testcontainers=true"

# IDs validos: los de la tabla de diseno (REQ-04).
$tableIds = @{}
foreach ($l in Get-Content (Join-Path $here "evidence\diseno-casos-REQ-04.md") -Encoding UTF8) {
  if ($l -match '^\| ((?:[DMIABC]\d+)|C-T) \|') { $tableIds[$Matches[1]] = $true }
}
# Hallazgos confirmados (evidence/s*-REQ-0*.md): se anotan, no cambian el veredicto.
$findings = @{
  "D4" = "H-1"; "D7" = "H-1"; "D8" = "H-1"; "D9" = "H-1"; "D12" = "H-2"; "D13" = "H-3"; "M8" = "H-4,H-5";
  "I3" = "H-6"; "I7" = "H-7"; "C-T" = "H-8"; "B1" = "H-9"; "B4" = "H-9"
}

# --------------------------------------------------------------------------- utilidades

$verdicts = New-Object System.Collections.ArrayList   # Suite, Verdict, Id, Desc
$suiteInfo = [ordered]@{}                             # Suite -> @{ Exit; Seconds; Note }

function Add-Verdict([string]$suite, [string]$verdict, [string]$name) {
  $n = $name.Trim() -replace '^S2 proveedor\s+', ''
  if ($n -match ' > ') { $n = ($n -split ' > ')[-1].Trim() }
  $id = "SIN-ID"; $desc = $n
  if ($n -match '^(C-T\.fix|C-T|[DMIABC]\d+[a-z]?)(?=\s|$|\[)') {
    $id = $Matches[1]; $desc = $n.Substring($id.Length).Trim()
  }
  if ($n -match '\["?([a-z_]+)"?\]\s*$') { $id = "$id[$($Matches[1])]" }
  if ($id -eq "SIN-ID") { $desc = $desc -replace '^SIN-ID\s+', '' }
  $base = ($id -replace '\[.*\]$', '') -replace '\.fix$', ''
  if ($base -match '^(C\d+)[a-z]$') { $base = $Matches[1] }
  if ($id -ne "SIN-ID" -and -not $tableIds.ContainsKey($base) -and $verdict -ne "ERROR") {
    $desc = "ID '$id' no esta en la tabla de REQ-04 - $desc"; $verdict = "ERROR"
  }
  if ($id -eq "SIN-ID" -and $verdict -ne "ERROR") { $desc = "test sin ID de caso: $desc"; $verdict = "ERROR" }
  [void]$verdicts.Add([pscustomobject]@{ Suite = $suite; Verdict = $verdict; Id = $id; Base = $base; Desc = $desc })
}

function Invoke-Compose([string]$log, [string[]]$composeArgs) {
  Write-Host ">> docker compose $($composeArgs -join ' ')" -ForegroundColor Cyan
  & docker compose @composeArgs 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath $log | Out-Null
  $code = $LASTEXITCODE
  Write-Host "   exit code: $code  (log: $log)"
  return $code
}

function Read-JUnit([string]$suite, [string[]]$files) {
  foreach ($f in $files) {
    [xml]$doc = Get-Content $f -Raw -Encoding UTF8
    foreach ($tc in $doc.SelectNodes("//testcase")) {
      $v = "PASS"
      if ($tc.SelectSingleNode("failure")) { $v = "FAIL" }
      elseif ($tc.SelectSingleNode("error")) { $v = "ERROR" }
      elseif ($tc.SelectSingleNode("skipped")) { $v = "ERROR" }   # un test omitido no es un PASS
      Add-Verdict $suite $v $tc.GetAttribute("name")
    }
  }
}

function Test-Leftovers([string]$suite) {
  $left = ""
  for ($i = 0; $i -lt 30; $i++) {
    $left = (& docker ps -aq --filter "label=$label") -join " "
    if (-not $left) { return }
    Start-Sleep -Seconds 2
  }
  Add-Verdict $suite "ERROR" "SIN-ID suite: quedaron contenedores de Testcontainers vivos: $left"
}

# --------------------------------------------------------------------------- Docker disponible

$dockerInfo = (& docker info --format "{{.ServerVersion}}" 2>&1) -join " "
$dockerOk = ($LASTEXITCODE -eq 0)
if (-not $dockerOk) { Write-Host "Docker no disponible: $dockerInfo" -ForegroundColor Magenta }

# --------------------------------------------------------------------------- suites

foreach ($s in $Suite) {
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  if (-not $dockerOk) {
    Add-Verdict $s "ERROR" "SIN-ID suite: Docker no disponible ($dockerInfo)"
    $suiteInfo[$s] = @{ Exit = -1; Seconds = 0; Note = "" }
    continue
  }
  if ($javaTag.ContainsKey($s)) {
    $useExp = $Experiment -and (-not $ExperimentSuite -or $ExperimentSuite -eq $s)
    $sub = $s; if ($useExp) { $sub = "$s-$Experiment" }
    $dir = Join-Path $runDir $sub
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    # Results.runDir() = results/<suite>/<run.id>[-<experimento>]: aqui suite=<corrida> y run.id=<suite>.
    $mvn = @("run", "--rm", "it", "mvn", "-B", "test", "-Dgroups=$($javaTag[$s])", "-Dsuite=$runId", "-Drun.id=$s",
      "-Dsurefire.reports=/workspace/delivery2/results/$runId/$sub/surefire")
    if ($useExp) { $mvn += "-Dexperiment=$Experiment" }
    $code = Invoke-Compose (Join-Path $dir "mvn.log") $mvn
    $xmls = @(Get-ChildItem -Path (Join-Path $dir "surefire") -Filter "TEST-*.xml" -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })
    if ($xmls.Count -eq 0) { Add-Verdict $s "ERROR" "SIN-ID suite: no hay reporte Surefire de esta corrida (ver $sub\mvn.log)" }
    else { Read-JUnit $s $xmls }
  } else {
    $dir = Join-Path $runDir $s
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $junit = "/workspace/delivery2/results/$runId/$s/junit.xml"
    $cmd = "cd apps/admin-ui && node_modules/.bin/vitest run --config /workspace/delivery2/contracts/consumer/vitest.config.mjs --reporter=verbose --reporter=junit --outputFile.junit=$junit"
    $code = Invoke-Compose (Join-Path $dir "vitest.log") @("--profile", "contract", "run", "--rm", "--entrypoint", "bash",
      "-e", "CONTRACT=/workspace/delivery2/contracts/organizations-api.json", "ui-contract", "-c", $cmd)
    $xml = Join-Path $dir "junit.xml"
    if (-not (Test-Path $xml)) { Add-Verdict $s "ERROR" "SIN-ID suite: no hay reporte JUnit de vitest (ver $s\vitest.log)" }
    else { Read-JUnit $s @($xml) }
  }
  Test-Leftovers $s
  $sw.Stop()
  $suiteInfo[$s] = @{ Exit = $code; Seconds = [int]$sw.Elapsed.TotalSeconds; Note = "" }
}

# --------------------------------------------------------------------------- veredicto por suite y global

# Cada ID aparece una sola vez POR SUITE. Entre suites se repiten a proposito: una interaccion del contrato
# K2 (C1...A3) se verifica en s2-proveedor y en s2-consumidor con el mismo ID.
$dups = $verdicts | Where-Object { $_.Id -ne "SIN-ID" } | Group-Object Suite, Id | Where-Object { $_.Count -gt 1 }
foreach ($d in $dups) { Add-Verdict ($d.Group[0].Suite) "ERROR" "SIN-ID ID duplicado en la suite: $($d.Group[0].Id) ($($d.Count) veces)" }

$suiteStatus = [ordered]@{}
foreach ($s in $suiteInfo.Keys) {
  $vs = @($verdicts | Where-Object { $_.Suite -eq $s })
  $nFail = @($vs | Where-Object { $_.Verdict -eq "FAIL" }).Count
  $nErr = @($vs | Where-Object { $_.Verdict -eq "ERROR" }).Count
  $exit = $suiteInfo[$s].Exit
  if ($vs.Count -eq 0) { Add-Verdict $s "ERROR" "SIN-ID suite: no produjo ningun veredicto (exit $exit)"; $status = "ERROR" }
  elseif ($nErr -gt 0) { $status = "ERROR" }
  elseif ($nFail -gt 0) { $status = "FAIL" }
  elseif ($exit -ne 0) { Add-Verdict $s "ERROR" "SIN-ID suite: el proceso termino con exit $exit sin ningun FAIL que lo explique"; $status = "ERROR" }
  else { $status = "PASS" }
  $suiteStatus[$s] = $status
}

$lines = New-Object System.Collections.ArrayList
$expTxt = ""; if ($Experiment) { $expTxt = " - experimento $Experiment" + $(if ($ExperimentSuite) { " (solo $ExperimentSuite)" } else { "" }) }
[void]$lines.Add("# Delivery 2 - Equipo F - corrida $runId - suites: $($Suite -join ', ')$expTxt")
[void]$lines.Add("# Docker: $(if ($dockerOk) { "servidor $dockerInfo" } else { "NO DISPONIBLE ($dockerInfo)" })")
foreach ($s in $suiteStatus.Keys) {
  $vs = @($verdicts | Where-Object { $_.Suite -eq $s })
  $p = @($vs | Where-Object { $_.Verdict -eq "PASS" }).Count
  $f = @($vs | Where-Object { $_.Verdict -eq "FAIL" }).Count
  $e = @($vs | Where-Object { $_.Verdict -eq "ERROR" }).Count
  [void]$lines.Add("")
  [void]$lines.Add("=== Suite $s : $($suiteStatus[$s])  ($p PASS, $f FAIL, $e ERROR; exit del servicio = $($suiteInfo[$s].Exit); $($suiteInfo[$s].Seconds) s)")
  $sorted = $vs | Sort-Object @{ e = { $_.Id -replace '[\d\[\.].*$', '' } }, @{ e = { if ($_.Id -match '(\d+)') { [int]$Matches[1] } else { 0 } } }, Id
  foreach ($v in $sorted) {
    $tag = ""
    if ($v.Verdict -eq "FAIL" -and $findings.ContainsKey($v.Base)) { $tag = " [$($findings[$v.Base])]" }
    [void]$lines.Add(("{0} {1}{2} {3}" -f $v.Verdict, $v.Id, $tag, $v.Desc))
  }
}
$all = @($verdicts)
$gp = @($all | Where-Object { $_.Verdict -eq "PASS" }).Count
$gf = @($all | Where-Object { $_.Verdict -eq "FAIL" }).Count
$ge = @($all | Where-Object { $_.Verdict -eq "ERROR" }).Count
$global = "PASS"; $exitCode = 0
if ($suiteStatus.Values -contains "FAIL") { $global = "FAIL"; $exitCode = 1 }
if ($suiteStatus.Values -contains "ERROR") { $global = "ERROR"; $exitCode = 2 }
$suitesTxt = ($suiteStatus.Keys | ForEach-Object { "$_=$($suiteStatus[$_])" }) -join ", "
$totalSec = 0; foreach ($s in $suiteInfo.Keys) { $totalSec += $suiteInfo[$s].Seconds }
[void]$lines.Add("")
[void]$lines.Add("=== RESUMEN GLOBAL: $global - $($all.Count) veredictos: $gp PASS, $gf FAIL, $ge ERROR - suites: $suitesTxt - $totalSec s - exit $exitCode")
[void]$lines.Add("    [H-#] = FAIL que corresponde a un hallazgo confirmado (evidence/s1-REQ-06.md, s3-REQ-07.md, s4-REQ-08.md, s2-REQ-09.md, flujos-REQ-10.md); sigue siendo FAIL.")

$summary = Join-Path $runDir "resumen.txt"
$lines | Set-Content -Path $summary -Encoding UTF8
foreach ($l in $lines) {
  if ($l -match '^FAIL') { Write-Host $l -ForegroundColor Red }
  elseif ($l -match '^ERROR') { Write-Host $l -ForegroundColor Magenta }
  elseif ($l -match '^===') { Write-Host $l -ForegroundColor Yellow }
  else { Write-Host $l }
}

$latest = Join-Path $here "results\latest"
if (Test-Path $latest) { Remove-Item -Recurse -Force $latest }
Copy-Item -Recurse $runDir $latest
Write-Host "Resumen: results\$runId\resumen.txt (copia en results\latest\)"
exit $exitCode
