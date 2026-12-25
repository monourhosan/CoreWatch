# grab.ps1 <id> : on an OnWear face detail page, taps Sync Watch Faces, waits for the new ota.bin and the install,
# then copies the face file to %TEMP%\corewatch-faces\market\<id>.bin
param([string]$id)
$adb='D:\Android\Sdk\platform-tools\adb.exe'
$s="$env:TEMP\corewatch-faces"
$ota='/sdcard/Android/data/com.linwear.top/files/Download/ota.bin'
New-Item -ItemType Directory -Force "$s\market" | Out-Null
$before = (& $adb shell md5sum $ota) -split ' ' | Select-Object -First 1
& $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
$x=[xml](& $adb shell cat /sdcard/ui.xml)
$n=$x.SelectNodes("//node[@resource-id='com.linwear.top:id/tv_sync_dial']") | Select-Object -First 1
if (-not $n) { "no sync button"; exit 1 }
$m=[regex]::Matches($n.bounds,'\d+'); & $adb shell input tap (([int]$m[0].Value+[int]$m[2].Value)/2) (([int]$m[1].Value+[int]$m[3].Value)/2)
$changed=$false
for ($i=0; $i -lt 40; $i++) { Start-Sleep 3; $now = (& $adb shell md5sum $ota) -split ' ' | Select-Object -First 1; if ($now -ne $before) { $changed=$true; break } }
if (-not $changed) { "ota.bin did not change"; exit 1 }
# wait for the install to finish (texts on screen settle; the watch restarts)
for ($i=0; $i -lt 30; $i++) {
  Start-Sleep 3
  & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
  $t = & $adb shell cat /sdcard/ui.xml
  $txt = ([regex]::Matches($t, 'text="([^"]+)"') | % { $_.Groups[1].Value }) -join ' | '
  if ($txt -notmatch '%|Syncing|syncing|Transferring|Installing|Downloading') { break }
}
"screen: $($txt.Substring(0,[Math]::Min(300,$txt.Length)))"
& $adb pull $ota "$s\market\$id.bin" | Out-Null
"saved $id : $((Get-Item "$s\market\$id.bin").Length) bytes"
