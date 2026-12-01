<#
.SYNOPSIS
  REQ-06 - Un solo comando que ejecuta las suites de Delivery 1 (una por tier) y reporta un
  veredicto por test: PASS | FAIL | ERROR <ID> <descripcion>.

.DESCRIPTION
  Tiers y servicio de docker compose que los ejecuta:
    datos  -> sql-tests   (tests/sql/*.sql; veredicto = lineas "PASS|FAIL <ID>" que imprime el oraculo SQL)
    logica -> java-tests  (OrganizationMemberValidatorTest; veredicto = XML de Surefire)
    api    -> java-tests  (OrganizationsResourceTest, OrganizationResourceTest; XML de Surefire)
    ui     -> ui-tests    (DetailOrganization.test.tsx; veredicto = reporte JUnit de vitest)

  Reglas (sin heuristicas, sin "|| true", sin echo como sustituto de un tier):
    - Un tier es PASS solo si su proceso termino con codigo 0, hay al menos un veredicto y ninguno es FAIL/ERROR.
    - Un tier es FAIL si algun test de ese tier esta en FAIL.
    - Un tier es ERROR si no llego a producir veredictos (no compila, BD caida, reporte ausente) o
      si el proceso fallo sin ningun FAIL que lo explique.
    - Codigo de salida: 0 = todo PASS; 1 = hay FAIL; 2 = hay ERROR (ERROR tiene prioridad).
  kc-db NO se arranca aqui (sql-tests corre con --no-deps): si la BD no esta disponible el tier
  de datos da ERROR. Arranquela antes con: docker compose up -d kc-db

  Salida: results/<yyyyMMdd-HHmmss>/ con los logs crudos, los reportes (surefire/, ui-junit.xml) y
  resumen.txt. results/latest/ es una copia de la ultima corrida.

.PARAMETER Tier
  todos (por defecto) | datos | logica | api | ui. Se pueden pasar varios: -Tier datos,ui

.EXAMPLE
  cd delivery1; pwsh ./run-tests.ps1
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\run-tests.ps1 -Tier api
#>
[CmdletBinding()]
param(
  [ValidateSet("todos", "datos", "logica", "api", "ui")]
  [string[]]$Tier = @("todos")
)

$ErrorActionPreference = "Continue"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$here = $PSScriptRoot
Set-Location $here
$keycloak = Join-Path (Split-Path $here -Parent) "keycloak"

if ($Tier -contains "todos") { $Tier = @("datos", "logica", "api", "ui") }

$runId = Get-Date -Format "yyyyMMdd-HHmmss"
$runDir = Join-Path $here "results\$runId"
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

$javaClasses = @{
  "logica" = @("OrganizationMemberValidatorTest")
  "api"    = @("OrganizationsResourceTest", "OrganizationResourceTest")
}
$uiTestFile = "src/organizations/DetailOrganization.test.tsx"
$idPattern = '(?:EP|EX|BV|DT|ST)-\d+\.\d+(?!\.)'

# --------------------------------------------------------------------------- utilidades

$verdicts = New-Object System.Collections.ArrayList   # objetos: Tier, Verdict, Id, Desc
$tierInfo = [ordered]@{}                              # Tier -> @{ Exit; Note }

function Add-Verdict([string]$tier, [string]$verdict, [string]$name) {
  $m = [regex]::Match($name, $idPattern)
  if ($m.Success) {
    $id = $m.Value
    $desc = ($name.Substring($m.Index + $m.Length)).Trim()
  } else {
    $id = "SIN-ID"
    $desc = $name.Trim()
  }
  [void]$verdicts.Add([pscustomobject]@{ Tier = $tier; Verdict = $verdict; Id = $id; Desc = $desc })
}

function Invoke-Compose([string]$logName, [string[]]$composeArgs) {
  $log = Join-Path $runDir $logName
  Write-Host ">> docker compose $($composeArgs -join ' ')" -ForegroundColor Cyan
  & docker compose @composeArgs 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath $log | Out-Null
  $code = $LASTEXITCODE
  Write-Host "   exit code: $code  (log: results\$runId\$logName)"
  return $code
}

# --------------------------------------------------------------------------- tier datos

if ($Tier -contains "datos") {
  $code = Invoke-Compose "datos-sql-tests.log" @("run", "--rm", "--no-deps", "sql-tests")
  $tierInfo["datos"] = @{ Exit = $code; Note = "" }
  foreach ($line in Get-Content (Join-Path $runDir "datos-sql-tests.log") -Encoding UTF8) {
    if ($line -match '^(PASS|FAIL) (.+?)( \[.*\]|: esperado .*)?$') {
      Add-Verdict "datos" $Matches[1] $Matches[2]
    } elseif ($line -match 'ERROR:' -and $line -notmatch 'RESUMEN') {
      # Error de la suite (no de un caso): BD inaccesible, fixture invalido, sintaxis...
      Add-Verdict "datos" "ERROR" ("suite: " + $line.Trim())
    } elseif ($line -match 'could not translate host name|Connection refused|connection to server') {
      Add-Verdict "datos" "ERROR" ("kc-db no disponible: " + $line.Trim())
    }
  }
}

# --------------------------------------------------------------------------- tiers logica y api

$javaTiers = @($Tier | Where-Object { $javaClasses.ContainsKey($_) })
if ($javaTiers.Count -gt 0) {
  $classes = @()
  foreach ($t in $javaTiers) { $classes += $javaClasses[$t] }
  $pattern = $classes -join ","
  $code = Invoke-Compose "java-tests.log" @("run", "--rm", "java-tests", "test", $pattern)

  $sfOut = Join-Path $runDir "surefire"
  New-Item -ItemType Directory -Force -Path $sfOut | Out-Null
  $sfDir = Join-Path $keycloak "services\target\surefire-reports"

  foreach ($t in $javaTiers) {
    $tierInfo[$t] = @{ Exit = $code; Note = ""; Group = "java" }
    foreach ($cls in $javaClasses[$t]) {
      $xml = Get-ChildItem -Path $sfDir -Filter "TEST-*.$cls.xml" -ErrorAction SilentlyContinue | Select-Object -First 1
      if (-not $xml) {
        Add-Verdict $t "ERROR" "$cls - no hay reporte Surefire de esta corrida (no compilo o no se ejecuto)"
        continue
      }
      Copy-Item $xml.FullName $sfOut
      [xml]$doc = Get-Content $xml.FullName -Raw -Encoding UTF8
      foreach ($tc in $doc.SelectNodes("//testcase")) {
        $v = "PASS"
        if ($tc.SelectSingleNode("failure")) { $v = "FAIL" }
        elseif ($tc.SelectSingleNode("error")) { $v = "ERROR" }
        elseif ($tc.SelectSingleNode("skipped")) { $v = "ERROR" }   # un test omitido no es un PASS
        Add-Verdict $t $v $tc.GetAttribute("name")
      }
    }
  }
}

# --------------------------------------------------------------------------- tier ui

if ($Tier -contains "ui") {
  $junit = "ui-junit.xml"
  $code = Invoke-Compose "ui-tests.log" @("run", "--rm", "ui-tests", "test", $uiTestFile,
    "--reporter=junit", "--outputFile.junit=/results/$runId/$junit")
  $tierInfo["ui"] = @{ Exit = $code; Note = "" }
  $junitPath = Join-Path $runDir $junit
  if (-not (Test-Path $junitPath)) {
    Add-Verdict "ui" "ERROR" "DetailOrganization.test.tsx - no hay reporte JUnit de esta corrida"
  } else {
    [xml]$doc = Get-Content $junitPath -Raw -Encoding UTF8
    foreach ($tc in $doc.SelectNodes("//testcase")) {
      $v = "PASS"
      if ($tc.SelectSingleNode("failure")) { $v = "FAIL" }
      elseif ($tc.SelectSingleNode("error")) { $v = "ERROR" }
      elseif ($tc.SelectSingleNode("skipped")) { $v = "ERROR" }
      Add-Verdict "ui" $v $tc.GetAttribute("name")
    }
  }
}

# --------------------------------------------------------------------------- veredicto por tier y global

# Cada ID debe aparecer exactamente una vez.
$dups = $verdicts | Where-Object { $_.Id -ne "SIN-ID" } | Group-Object Id | Where-Object { $_.Count -gt 1 }
foreach ($d in $dups) {
  Add-Verdict ($d.Group[0].Tier) "ERROR" "ID duplicado en el resumen: $($d.Name) ($($d.Count) veces)"
}

$tierStatus = [ordered]@{}
foreach ($t in $tierInfo.Keys) {
  $vs = @($verdicts | Where-Object { $_.Tier -eq $t })
  $nFail = @($vs | Where-Object { $_.Verdict -eq "FAIL" }).Count
  $nErr = @($vs | Where-Object { $_.Verdict -eq "ERROR" }).Count
  $exit = $tierInfo[$t].Exit
  # logica y api comparten UNA corrida de Maven (mismo exit code). Si ese exit != 0 lo explican los FAIL
  # del otro tier Java de la misma corrida, no es un error de este tier.
  if ($exit -ne 0 -and $tierInfo[$t].Group -eq "java" -and $nFail -eq 0 -and $nErr -eq 0) {
    $javaFails = @($verdicts | Where-Object { $tierInfo.Contains($_.Tier) -and $tierInfo[$_.Tier].Group -eq "java" -and $_.Verdict -eq "FAIL" }).Count
    if ($javaFails -gt 0) { $exit = 0; $tierInfo[$t].Note = " (exit Maven $($tierInfo[$t].Exit) explicado por FAIL del otro tier Java)" }
  }
  if ($vs.Count -eq 0) {
    Add-Verdict $t "ERROR" "el tier no produjo ningun veredicto (exit $exit)"
    $status = "ERROR"
  } elseif ($nErr -gt 0) { $status = "ERROR" }
  elseif ($nFail -gt 0) { $status = "FAIL" }
  elseif ($exit -ne 0) {
    Add-Verdict $t "ERROR" "el proceso termino con exit $exit sin ningun FAIL que lo explique"
    $status = "ERROR"
  } else { $status = "PASS" }
  $tierStatus[$t] = $status
}

$lines = New-Object System.Collections.ArrayList
[void]$lines.Add("# Delivery 1 - Equipo F - corrida $runId - tiers: $($Tier -join ', ')")
foreach ($t in $tierStatus.Keys) {
  $vs = @($verdicts | Where-Object { $_.Tier -eq $t })
  $p = @($vs | Where-Object { $_.Verdict -eq "PASS" }).Count
  $f = @($vs | Where-Object { $_.Verdict -eq "FAIL" }).Count
  $e = @($vs | Where-Object { $_.Verdict -eq "ERROR" }).Count
  [void]$lines.Add("")
  [void]$lines.Add("=== Tier $t : $($tierStatus[$t])  ($p PASS, $f FAIL, $e ERROR; exit del servicio = $($tierInfo[$t].Exit))$($tierInfo[$t].Note)")
  # Orden estable por ID (Surefire no garantiza el orden de ejecucion): tecnica, grupo, numero.
  $sorted = $vs | Sort-Object @{ e = { $_.Id -replace '-.*$', '' } },
    @{ e = { if ($_.Id -match '-(\d+)\.') { [int]$Matches[1] } else { 0 } } },
    @{ e = { if ($_.Id -match '\.(\d+)$') { [int]$Matches[1] } else { 0 } } }
  foreach ($v in $sorted) { [void]$lines.Add(("{0} {1} {2}" -f $v.Verdict, $v.Id, $v.Desc)) }
}
$all = @($verdicts)
$gp = @($all | Where-Object { $_.Verdict -eq "PASS" }).Count
$gf = @($all | Where-Object { $_.Verdict -eq "FAIL" }).Count
$ge = @($all | Where-Object { $_.Verdict -eq "ERROR" }).Count
$global = "PASS"; $exitCode = 0
if ($tierStatus.Values -contains "FAIL") { $global = "FAIL"; $exitCode = 1 }
if ($tierStatus.Values -contains "ERROR") { $global = "ERROR"; $exitCode = 2 }
$tiersTxt = ($tierStatus.Keys | ForEach-Object { "$_=$($tierStatus[$_])" }) -join ", "
[void]$lines.Add("")
[void]$lines.Add("=== RESUMEN GLOBAL: $global - $($all.Count) veredictos: $gp PASS, $gf FAIL, $ge ERROR - tiers: $tiersTxt - exit $exitCode")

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
