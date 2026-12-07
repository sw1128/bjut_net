param(
    [Parameter(Mandatory=$true)][string]$OriginalApk,
    [string]$ToolsDir = "$env:LOCALAPPDATA\bjut-android-build",
    [string]$KeyStore = (Join-Path $ToolsDir 'local-test.p12'),
    [string]$OutputApk = (Join-Path $PSScriptRoot 'BJUT-WiFi-Fix-3.8-wifi.7.apk')
)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$baseHash = (Get-FileHash -LiteralPath $OriginalApk).Hash
$official38Hash = '24119D90ED67BD2E3A1C40FF7AD0CE5629AB49769962E88EDAC204ABD77E615B'
$fromWifi6 = $baseHash -eq 'C71AE3DF266DCA661047967E6C35AF2E6965E3729DD519B9653094FC5A559B8A'
if (!$fromWifi6 -and $baseHash -ne $official38Hash) {
    throw "Expected the original 3.8 (38) APK linked in the upstream README (SHA-256: $official38Hash) or the verified 3.8-wifi.6 APK. Actual SHA-256: $baseHash."
}
$jdk=(Get-ChildItem -LiteralPath $ToolsDir -Directory -Filter 'zulu*'|Select-Object -First 1).FullName
$env:JAVA_HOME=$jdk
$env:Path="$jdk\bin;$env:Path"
$bt=Join-Path $ToolsDir 'android-15'
$work=Join-Path $env:TEMP ('bjut-wifi-package-'+[guid]::NewGuid().ToString('N'))
$decoded=Join-Path $work 'decoded'
$null=New-Item -ItemType Directory -Force "$work\classes","$work\dex"
$decodeOptions = if ($fromWifi6) { '--no-src' } else { '--no-debug-info' }
& java -jar "$ToolsDir\apktool.jar" d $decodeOptions -p "$work\framework" -o $decoded $OriginalApk
function Change-Text($path,$old,$new) {
    $s=[IO.File]::ReadAllText($path)
    if(!$s.Contains($old)){throw "Patch target missing in $path"}
    [IO.File]::WriteAllText($path,$s.Replace($old,$new),[Text.UTF8Encoding]::new($false))
}
if ($fromWifi6) {
    Change-Text "$decoded\apktool.yml" 'versionCode: 43' 'versionCode: 44'
    Change-Text "$decoded\apktool.yml" 'versionName: 3.8-wifi.6' 'versionName: 3.8-wifi.7'
} else {
    $manifest=Join-Path $decoded 'AndroidManifest.xml'
    Change-Text $manifest 'package="com.example.bjut_net"' 'package="org.bjutfix.assistant"'
    Change-Text $manifest 'android:authorities="com.example.bjut_net.' 'android:authorities="org.bjutfix.assistant.'
    Change-Text $manifest 'android:allowBackup="true"' 'android:allowBackup="false"'
    Change-Text $manifest '<application ' '<uses-permission android:name="android.permission.CHANGE_NETWORK_STATE"/><application '
    Change-Text $manifest '</application>' '<activity android:name="org.bjutfix.PortalActivity" android:exported="false" android:process=":portal" android:configChanges="orientation|keyboardHidden|screenSize|screenLayout|smallestScreenSize" android:theme="@android:style/Theme.Material.Light.NoActionBar"/></application>'
    Change-Text "$decoded\res\values\strings.xml" '<string name="app_name">BJUT校园网助手</string>' '<string name="app_name">BJUT校园网助手·修复版</string>'
    Change-Text "$decoded\apktool.yml" 'versionCode: 38' 'versionCode: 44'
    Change-Text "$decoded\apktool.yml" 'versionName: 3.8' 'versionName: 3.8-wifi.7'
    $listener=Join-Path $decoded 'smali\com\example\bjut_net\ui\auth\AuthFragment$a.smali'
    $body=[IO.File]::ReadAllText($listener)
    $start=$body.IndexOf('    new-instance v2, Ljava/lang/Thread;')
    $end=$body.IndexOf('    return-void',$start)
    if($start -lt 0 -or $end -lt 0 -or !$body.Substring($start,$end-$start).Contains('Lz1/a;')){throw 'Unexpected authentication listener.'}
    $hook=@'
    invoke-virtual {p1}, Landroidx/fragment/app/o;->f()Landroidx/fragment/app/r;
    move-result-object v2
    invoke-static {v2, v0, v1}, Lorg/bjutfix/PortalActivity;->launch(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;)V
'@
    [IO.File]::WriteAllText($listener,$body.Substring(0,$start)+$hook+[Environment]::NewLine+$body.Substring($end))
    # Replace the retired self-service screen at its normal fragment entry point.
    $center=Join-Path $decoded 'smali\com\example\bjut_net\ui\center\CenterFragment.smali'
    function Set-MethodBody($path,$signature,$newBody){
        $s=[IO.File]::ReadAllText($path)
        $pattern='(?ms)^(\.method '+[regex]::Escape($signature)+'\r?\n).*?(^\.end method)'
        if([regex]::Matches($s,$pattern).Count -ne 1){throw "Unexpected method: $signature"}
        $s=[regex]::Replace($s,$pattern,{param($m) $m.Groups[1].Value+$newBody+[Environment]::NewLine+$m.Groups[2].Value})
        [IO.File]::WriteAllText($path,$s)
    }
    Set-MethodBody $center 'public final x(Landroid/view/LayoutInflater;Landroid/view/ViewGroup;Landroid/os/Bundle;)Landroid/view/View;' @'
    .locals 2
    invoke-virtual {p0}, Landroidx/fragment/app/o;->f()Landroidx/fragment/app/r;
    move-result-object v0
    invoke-static {v0, p1, p2}, Lorg/bjutfix/QuotaPanel;->create(Landroid/app/Activity;Landroid/view/LayoutInflater;Landroid/view/ViewGroup;)Landroid/view/View;
    move-result-object v1
    return-object v1
'@
    Set-MethodBody $center 'public final E()V' @'
    .locals 1
    const/4 v0, 0x1
    iput-boolean v0, p0, Landroidx/fragment/app/o;->G:Z
    return-void
'@
    $main=Join-Path $decoded 'smali\com\example\bjut_net\MainActivity.smali'
    $m=[IO.File]::ReadAllText($main)
    $oldThread='(?s)new-instance p1, Ljava/lang/Thread;\s+new-instance v0, Ln/x;\s+const/4 v1, 0x6\s+invoke-direct \{v0, v1, p0\}, Ln/x;-><init>\(ILjava/lang/Object;\)V\s+invoke-direct \{p1, v0\}, Ljava/lang/Thread;-><init>\(Ljava/lang/Runnable;\)V\s+invoke-virtual \{p1\}, Ljava/lang/Thread;->start\(\)V'
    if([regex]::Matches($m,$oldThread).Count -ne 1){throw 'Legacy monitor not found'}
    [IO.File]::WriteAllText($main,[regex]::Replace($m,$oldThread,'invoke-static {p0}, Lorg/bjutfix/QuotaJob;->schedule(Landroid/content/Context;)V'))
    $auth=Join-Path $decoded 'smali\com\example\bjut_net\ui\auth\AuthFragment.smali'
    $s=[IO.File]::ReadAllText($auth)
    $i=$s.IndexOf('.method public final C(Landroid/view/MenuItem;)Z')
    $j=$s.IndexOf('    :cond_0',$i)
    $k=$s.IndexOf('    :cond_1',$j)
    if($i -lt 0 -or $j -lt $i -or $k -lt $j -or !$s.Substring($j,$k-$j).Contains('warningPercentage')){throw 'Settings hook not found'}
    $settings=@'
    :cond_0
    invoke-virtual {p0}, Landroidx/fragment/app/o;->f()Landroidx/fragment/app/r;
    move-result-object p1
    invoke-static {p1}, Lorg/bjutfix/QuotaJob;->settings(Landroid/app/Activity;)V
    const/4 p1, 0x1
    return p1
'@
    [IO.File]::WriteAllText($auth,$s.Substring(0,$j)+$settings+[Environment]::NewLine+$s.Substring($k))
    Change-Text $manifest '</application>' '<service android:name="org.bjutfix.QuotaJob" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="false"/></application>'
    Change-Text $manifest '</application>' '<service android:name="org.bjutfix.PortalService" android:exported="false" android:process=":portal"/></application>'
}
foreach($asset in @('portal-form.js','self-login.js','booking-result.js','online-devices.js','booking.js','dashboard.js')){
    Copy-Item -LiteralPath "$PSScriptRoot\$asset" -Destination "$decoded\assets\$asset"
}
& javac -encoding UTF-8 --release 8 -classpath "$ToolsDir\android.jar" -d "$work\classes" "$PSScriptRoot\PortalService.java" "$PSScriptRoot\PortalActivity.java" "$PSScriptRoot\QuotaPanel.java" "$PSScriptRoot\QuotaJob.java" "$PSScriptRoot\Usage.java" "$PSScriptRoot\SelfLogin.java"
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory("$work\classes","$work\patch.jar")
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 23 --lib "$ToolsDir\android.jar" --output "$work\dex" "$work\patch.jar"
if ($fromWifi6) {
    Copy-Item -LiteralPath "$work\dex\classes.dex" -Destination "$decoded\classes2.dex"
}
& java -jar "$ToolsDir\apktool.jar" b -p "$work\framework" $decoded -o "$work\original-layout.apk"
if (!$fromWifi6) {
    $zip=[IO.Compression.ZipFile]::Open($work+'\original-layout.apk',[IO.Compression.ZipArchiveMode]::Update)
    try { [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$work\dex\classes.dex",'classes2.dex') } finally { $zip.Dispose() }
}
& "$bt\zipalign.exe" -f -p 4 "$work\original-layout.apk" "$work\aligned.apk"
if (!(Test-Path -LiteralPath $KeyStore)){
    $password=[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
    [IO.File]::WriteAllText("$KeyStore.pass",$password)
    & keytool -genkeypair -storetype PKCS12 -keystore $KeyStore -storepass:file "$KeyStore.pass" -alias wifi -keyalg RSA -keysize 3072 -validity 3650 -dname 'CN=BJUT WiFi Local Test'
}
& java -jar "$bt\lib\apksigner.jar" sign --v4-signing-enabled false --ks $KeyStore --ks-pass "file:$KeyStore.pass" --out "$work\verified.apk" "$work\aligned.apk"
& java -jar "$bt\lib\apksigner.jar" verify --verbose "$work\verified.apk"
& "$bt\aapt.exe" dump badging "$work\verified.apk" | Select-String '^package:|^launchable-activity:'
Copy-Item -LiteralPath "$work\verified.apk" -Destination $OutputApk
