param(
  [string]$Jdk,
  [string]$BuildTools,
  [string]$AndroidJar,
  [Alias('Icon','IconPath','AppIconPath')]
  [ValidateNotNullOrEmpty()][string]$AppIcon
)
$ErrorActionPreference = 'Stop'

# Explicit arguments override the local toolchain and the system SDK.
$tools = Join-Path $PSScriptRoot 'work\tools'
$sdk = $env:ANDROID_HOME
if (!$sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (!$Jdk) {
  $localJdk = Join-Path $tools 'jdk\zulu17.70.201-ca-jdk17.0.21.1-win_x64'
  if (Test-Path -LiteralPath "$localJdk\bin\javac.exe") { $Jdk = $localJdk }
  else { $Jdk = $env:JAVA_HOME }
}
if (!$BuildTools) {
  $localBuildTools = Join-Path $tools 'build-tools\android-16'
  if (Test-Path -LiteralPath "$localBuildTools\aapt2.exe") { $BuildTools = $localBuildTools }
  elseif ($sdk) { $BuildTools = Join-Path $sdk 'build-tools\36.0.0' }
}
if (!$AndroidJar) {
  $localJar = Join-Path $tools 'platform\android-36\android.jar'
  if (Test-Path -LiteralPath $localJar) { $AndroidJar = $localJar }
  elseif ($sdk) { $AndroidJar = Join-Path $sdk 'platforms\android-36\android.jar' }
}
if (!$Jdk) { throw 'Set JAVA_HOME to a JDK 17 directory or use -Jdk.' }
if (!$BuildTools -or !$AndroidJar) {
  throw 'Set ANDROID_HOME to the Android SDK directory or use -BuildTools and -AndroidJar. See README.md.'
}

function Invoke-CheckedTool {
  param([string]$CommandPath, [string[]]$Arguments)
  & $CommandPath @Arguments
  if ($LASTEXITCODE -ne 0) { throw "Failure: $CommandPath ($LASTEXITCODE)" }
}
$main = Join-Path $PSScriptRoot 'app\src\main'
$out = Join-Path $PSScriptRoot ('work\build\' + [guid]::NewGuid().ToString('N'))
$bin = Join-Path $PSScriptRoot 'build'
$key = Join-Path $PSScriptRoot 'work\debug.keystore'
$version = '0.4.8'
$suffix = if ($AppIcon) { '-custom' } else { '' }
$apk = Join-Path $bin "sleepy-dd-$version$suffix.apk"
$java = "$Jdk\bin\java.exe"
$classes = "$out\classes"
foreach ($dir in @($bin,$out,$classes,"$out\gen","$out\dex")) {
  [IO.Directory]::CreateDirectory($dir) | Out-Null
}
foreach ($p in @($java, "$Jdk\bin\javac.exe", "$Jdk\bin\jar.exe", "$Jdk\bin\keytool.exe",
                 "$BuildTools\aapt2.exe", "$BuildTools\zipalign.exe", "$BuildTools\lib\d8.jar",
                 "$BuildTools\lib\apksigner.jar", $AndroidJar)) {
  if (!(Test-Path -LiteralPath $p)) { throw "Tool missing: $p" }
}
# Stage a fresh launcher bitmap, without copying the file name or image metadata.
# The home page uses the same resource via ApplicationInfo.icon.
function Write-LauncherBitmap([string]$InputPath,[string]$Destination) {
  $file = Get-Item -LiteralPath $InputPath -ErrorAction Stop
  if ($file -isnot [IO.FileInfo] -or $file.Extension -notin '.png','.jpg','.jpeg' -or $file.Length -gt 16MB) {
    throw '-AppIcon requires a PNG or JPEG file up to 16 MB.'
  }
  Add-Type -AssemblyName System.Drawing
  $image = $canvas = $graphics = $null
  try {
    $image = [Drawing.Image]::FromFile($file.FullName)
    if ($image.RawFormat.Guid -notin @([Drawing.Imaging.ImageFormat]::Png.Guid,[Drawing.Imaging.ImageFormat]::Jpeg.Guid) -or
        $image.Width -gt 8192 -or $image.Height -gt 8192) {
      throw 'Use a PNG or JPEG with each dimension at most 8192 pixels.'
    }
    $size = 192
    $canvas = [Drawing.Bitmap]::new($size,$size,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics = [Drawing.Graphics]::FromImage($canvas)
    $graphics.Clear([Drawing.Color]::Transparent)
    $graphics.InterpolationMode = [Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $graphics.PixelOffsetMode = [Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $scale = $size / [Math]::Max($image.Width,$image.Height)
    $w = [Math]::Max(1,[int][Math]::Round($scale*$image.Width))
    $h = [Math]::Max(1,[int][Math]::Round($scale*$image.Height))
    $bounds = [Drawing.Rectangle]::new([int](($size-$w)/2),[int](($size-$h)/2),$w,$h)
    $graphics.DrawImage($image,$bounds,0,0,$image.Width,$image.Height,[Drawing.GraphicsUnit]::Pixel)
    $canvas.Save($Destination,[Drawing.Imaging.ImageFormat]::Png)
  } finally {
    if ($graphics) { $graphics.Dispose() }
    if ($canvas) { $canvas.Dispose() }
    if ($image) { $image.Dispose() }
  }
}

$manifest = "$main\AndroidManifest.xml"
$resources = @('-R',"$out\res.zip")
if ($AppIcon) {
  $icons = "$out\custom-res\mipmap-xxxhdpi"
  [IO.Directory]::CreateDirectory($icons) | Out-Null
  Write-LauncherBitmap $AppIcon "$icons\launcher.png"
  Invoke-CheckedTool "$BuildTools\aapt2.exe" @('compile','--dir',"$out\custom-res",'-o',"$out\icons.zip")
  $resources += @('-R',"$out\icons.zip")
  [xml]$custom = [IO.File]::ReadAllText($manifest)
  $custom.manifest.application.SetAttribute('icon','http://schemas.android.com/apk/res/android','@mipmap/launcher') | Out-Null
  $manifest = "$out\AndroidManifest.xml"
  $custom.Save($manifest)
}
$flags = @('-encoding','UTF-8','--release','8')
$testRunner = Join-Path $PSScriptRoot 'test\run-tests.ps1'
if (Test-Path -LiteralPath $testRunner -PathType Leaf) {
  & $testRunner -Jdk $Jdk
}
Invoke-CheckedTool "$BuildTools\aapt2.exe" @('compile','--dir',"$main\res",'-o',"$out\res.zip")
Invoke-CheckedTool "$BuildTools\aapt2.exe" (@('link','-o',"$out\base.apk",'-I',$AndroidJar,'--manifest',$manifest,'--java',"$out\gen",'--auto-add-overlay') + $resources)
$sources = @(Get-ChildItem -LiteralPath "$main\java","$out\gen" -Recurse -File -Filter '*.java' | Select-Object -ExpandProperty FullName)
Invoke-CheckedTool "$Jdk\bin\javac.exe" ($flags + @('-cp',$AndroidJar,'-d',$classes) + $sources)
Invoke-CheckedTool "$Jdk\bin\jar.exe" @('cf',"$out\classes.jar",'-C',$classes,'.')
Invoke-CheckedTool $java @('-cp',"$BuildTools\lib\d8.jar",'com.android.tools.r8.D8','--min-api','26','--lib',$AndroidJar,'--output',"$out\dex","$out\classes.jar")
Add-Type -AssemblyName System.IO.Compression.FileSystem
$package = [IO.Compression.ZipFile]::Open("$out\base.apk",[IO.Compression.ZipArchiveMode]::Update)
try {
  [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($package,"$out\dex\classes.dex",'classes.dex',[IO.Compression.CompressionLevel]::NoCompression) | Out-Null
} finally { $package.Dispose() }
Invoke-CheckedTool "$BuildTools\zipalign.exe" @('-f','4',"$out\base.apk","$out\aligned.apk")
if (!(Test-Path -LiteralPath $key)) {
  Invoke-CheckedTool "$Jdk\bin\keytool.exe" @('-genkeypair','-alias','androiddebugkey','-keystore',$key,'-storepass','android','-keypass','android','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=ddSleep Debug,O=Android,C=CN')
}
Invoke-CheckedTool $java @('-jar',"$BuildTools\lib\apksigner.jar",'sign','--ks',$key,'--ks-pass','pass:android','--v4-signing-enabled','false','--out',$apk,"$out\aligned.apk")
Invoke-CheckedTool $java @('-jar',"$BuildTools\lib\apksigner.jar",'verify','--verbose',$apk)
Invoke-CheckedTool "$BuildTools\zipalign.exe" @('-c','4',$apk)
Get-FileHash -LiteralPath $apk | Format-List Algorithm,Hash,Path
