# From OnWear's "My Watch Faces" grid: open each face, sync it, copy the file. Ends back on the grid.
# grab_all.ps1 [id,id,...]  limits the run to those faces.
param([string[]]$only)
$adb='D:\Android\Sdk\platform-tools\adb.exe'
$s="$env:TEMP\corewatch-faces"
$tiles = @(
  @('4678',540,420), @('4708',180,850), @('4749',540,850), @('4773',900,850),
  @('4726',180,1270), @('4702',540,1270), @('4770',900,1270),
  @('4599',180,1695), @('4761',540,1695), @('4682',900,1695),
  @('4681',180,2120), @('4703',540,2120)
)
function Get-Ui { & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null; [xml](& $adb shell cat /sdcard/ui.xml) }
function Tap-Node($n) { $m=[regex]::Matches($n.bounds,'\d+'); & $adb shell input tap (([int]$m[0].Value+[int]$m[2].Value)/2) (([int]$m[1].Value+[int]$m[3].Value)/2) }
# Gets to the "My Watch Faces" grid from OnWear's My page, the Face Center, or a face page.
function Go-Grid {
  for ($k=0; $k -lt 6; $k++) {
    $x = Get-Ui
    $title = $x.SelectNodes("//node[@resource-id='com.linwear.top:id/tv_title']") | Select-Object -First 1
    if ($title -and $title.text -eq 'My Watch Faces') { return $true }
    $c = $x.SelectNodes("//node[@text='Change your Watch face']") | Select-Object -First 1
    if ($c) { Tap-Node $c; Start-Sleep 5; continue }
    if ($title -and $title.text -eq 'Watch Face Center') {
      $myTab = $x.SelectNodes("//node[@resource-id='com.linwear.top:id/tv_tab_title' and @text='My']") | Select-Object -First 1
      $sec = $x.SelectNodes("//node[@text='My Watch Faces']") | Select-Object -First 1
      if ($sec) { $m=[regex]::Matches($sec.bounds,'\d+'); & $adb shell input tap 980 (([int]$m[1].Value+[int]$m[3].Value)/2); Start-Sleep 4; continue }
      if ($myTab) { Tap-Node $myTab; Start-Sleep 4; continue }
    }
    & $adb shell input keyevent KEYCODE_BACK; Start-Sleep 3
  }
  return $false
}
foreach ($t in $tiles) {
  $id=$t[0]
  if ($only -and $id -notin $only) { continue }
  if (Test-Path "$s\market\$id.bin") { "skip $id"; continue }
  if (-not (Go-Grid)) { "lost the face list"; break }
  # Find the face's label on the grid (scrolling if needed) and tap the picture just above it.
  $label = $null
  for ($k=0; $k -lt 4 -and -not $label; $k++) {
    $label = (Get-Ui).SelectNodes("//node[@resource-id='com.linwear.top:id/dial_name' and @text='$id']") | Select-Object -First 1
    if (-not $label) { & $adb shell input swipe 540 1700 540 900 400; Start-Sleep 2 }
  }
  if (-not $label) { for ($k=0; $k -lt 4 -and -not $label; $k++) { & $adb shell input swipe 540 900 540 1700 400; Start-Sleep 2; $label = (Get-Ui).SelectNodes("//node[@resource-id='com.linwear.top:id/dial_name' and @text='$id']") | Select-Object -First 1 } }
  if (-not $label) { "$id not on the list"; continue }
  $m=[regex]::Matches($label.bounds,'\d+')
  & $adb shell input tap (([int]$m[0].Value+[int]$m[2].Value)/2) ([Math]::Max(300, [int]$m[1].Value - 150)); Start-Sleep 4
  & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
  $x = & $adb shell cat /sdcard/ui.xml
  if ($x -notmatch "ID: $id") { "could not open $id"; & $adb shell input keyevent KEYCODE_BACK; Start-Sleep 3; continue }
  if ($x -notmatch 'text="Free"' ) { "$id is not free, skipped"; & $adb shell input keyevent KEYCODE_BACK; Start-Sleep 3; continue }
  & "$PSScriptRoot\grab.ps1" $id | Select-Object -Last 1
  & $adb shell input keyevent KEYCODE_BACK; Start-Sleep 3
}
