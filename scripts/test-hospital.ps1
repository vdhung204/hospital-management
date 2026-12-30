param(
    [switch]$Browser,
    [ValidateRange(1024,65535)][int]$ApiPort = 8080,
    [ValidateRange(1024,65535)][int]$WebPort = 5173,
    [string]$MySqlBin = 'C:\Program Files\MySQL\MySQL Server 8.4\bin'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$bin = $MySqlBin
$tmp = Join-Path ([IO.Path]::GetTempPath()) ('hospital-tests-' + [guid]::NewGuid().ToString('N'))
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
$listener.Start()
$port = $listener.LocalEndpoint.Port
$listener.Stop()
$server = $null
$api = $null
$web = $null
$vars = @('HOSPITAL_JWT_SECRET','HOSPITAL_CORS_ORIGINS','SERVER_PORT','VITE_API_BASE_URL','HM16_PORT','HM16_PASSWORD','SPRING_DATASOURCE_PASSWORD','SPRING_DATASOURCE_URL','SPRING_DATASOURCE_USERNAME','SPRING_JPA_HIBERNATE_DDL_AUTO')
$original = @{}
foreach($key in $vars){ $original[$key]=[Environment]::GetEnvironmentVariable($key) }
if(!(Test-Path "$bin/mysqld.exe")){throw 'Use -MySqlBin to specify the MySQL bin folder'}
if($Browser -and ($ApiPort -eq $WebPort -or (Get-NetTCPConnection -State Listen | Where-Object LocalPort -In $ApiPort,$WebPort))){
    throw "Test ports $ApiPort and $WebPort must be distinct and free."
}
Push-Location "$root/Backend"
try {
    if(Test-Path $tmp){throw 'exists'}; New-Item -ItemType Directory $tmp | Out-Null
    $dbargs=@('--no-defaults',"--datadir=`"$tmp/db`"","--port=$port",'--bind-address=127.0.0.1','--mysqlx=OFF','--console')
    $init=Start-Process "$bin/mysqld.exe" -ArgumentList ($dbargs+'--initialize-insecure') -WindowStyle Hidden -Wait -PassThru -RedirectStandardError "$tmp/init.log"
    if($init.ExitCode){throw 'init'}
    $pw=[guid]::NewGuid().ToString('N')
    Set-Content -Encoding ascii -LiteralPath "$tmp/setup.sql" -Value "ALTER USER 'root'@'localhost' IDENTIFIED BY '$pw';`nCREATE DATABASE hm174_test;`nCREATE DATABASE hm16_test;`nCREATE DATABASE hm25_test;`nCREATE DATABASE hm26_test CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;`nCREATE DATABASE hm_ui_test;"
    Set-Content -Encoding ascii -LiteralPath "$tmp/client.ini" -Value "[client]`nuser=root`npassword=$pw`nhost=127.0.0.1`nport=$port"
    $server=Start-Process "$bin/mysqld.exe" -ArgumentList ($dbargs+"--init-file=`"$tmp/setup.sql`"") -WindowStyle Hidden -RedirectStandardError "$tmp/server.log" -PassThru
    for($i=0;$i -lt 30;$i++){
        if($server.HasExited){throw 'server stopped'}
        Start-Sleep -Seconds 1
        if(Select-String -Path "$tmp/server.log" -Pattern 'ready for connections' -Quiet){break}
    }
    $actual=& "$bin/mysql.exe" "--defaults-file=$tmp/client.ini" --batch --skip-column-names --raw -e 'select @@datadir'
    if(!$actual -or [IO.Path]::GetFullPath($actual).TrimEnd('\') -ne (Join-Path $tmp 'db')){throw 'Unexpected datadir'}
    
    $env:HOSPITAL_JWT_SECRET=[guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    $env:HOSPITAL_CORS_ORIGINS="http://localhost:$WebPort"
    $env:VITE_API_BASE_URL="http://localhost:$ApiPort/api"
    $env:SERVER_PORT="$ApiPort"
    # Kiểm tra baseline trên schema trống, không dùng Hibernate tự tạo bảng.
    foreach($file in @('27-baseline.sql','27-demo.sql','28-technician-role.sql','26-reception.sql','25-payment-reference.sql','27-audit.sql')){
        & "$bin/mysql.exe" "--defaults-file=$tmp/client.ini" --default-character-set=utf8mb4 hm26_test -e "source sql/$file"
        if($LASTEXITCODE){throw "SQL failed: $file"}
    }
    $env:HM16_PORT="$port"
    $env:HM16_PASSWORD=$pw
    $env:SPRING_DATASOURCE_PASSWORD=$pw
    $env:SPRING_DATASOURCE_USERNAME='root'
    $env:SPRING_DATASOURCE_URL="jdbc:mysql://127.0.0.1:$port/hm174_test?allowPublicKeyRetrieval=true&useSSL=false"
    $env:SPRING_JPA_HIBERNATE_DDL_AUTO='update'
    & .\mvnw.cmd "-Dtest=*Test,*Tests,*IT" package
    if($LASTEXITCODE){throw 'Maven failed'}
    Set-Location "$root/Frontend"
    & npm.cmd run build -- --outDir "$tmp/web"
    if($LASTEXITCODE){throw 'Frontend build failed'}
    if($Browser){
        & npm.cmd install --prefix "$tmp" --ignore-scripts --no-audit --no-fund playwright-core@1.66.1
        if($LASTEXITCODE){throw 'Playwright install failed'}
        Copy-Item "$PSScriptRoot/portal.cjs" -Destination $tmp
        $env:SPRING_DATASOURCE_URL=$env:SPRING_DATASOURCE_URL.Replace('hm174_test','hm_ui_test')
        $java = (Get-Command java.exe).Source
        if($java -like '*javapath*'){
            $settings = Start-Process $java -ArgumentList '-XshowSettings:properties','-version' -Wait -WindowStyle Hidden -RedirectStandardError "$tmp/java.log"
            $homeLine = (Select-String -Path "$tmp/java.log" -Pattern '^\s*java.home = ' | Select-Object -First 1).Line
            $java = Join-Path ($homeLine.Split('=',2)[1].Trim()) 'bin/java.exe'
        }
        $jar=(Get-ChildItem "$root/Backend/target/hospital-mis-*.jar" | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
        $api=Start-Process $java -ArgumentList '-jar',"`"$jar`"",'--server.address=127.0.0.1','--spring.jpa.show-sql=false' -PassThru -WindowStyle Hidden -RedirectStandardOutput "$tmp/api.log" -RedirectStandardError "$tmp/apiErr.log"
        $web=Start-Process node -ArgumentList 'node_modules/vite/bin/vite.js', 'preview','--outDir',"`"$tmp/web`"",'--port',"$WebPort",'--strictPort' -PassThru -WindowStyle Hidden -RedirectStandardOutput "$tmp/ui.log" -RedirectStandardError "$tmp/uiErr.log"
        for($i=0;$i -lt 90;$i++){
            Start-Sleep -Seconds 1
            if($api.HasExited -or $web.HasExited){throw "Startup failed. Check $tmp"}
            if(Select-String -Path "$tmp/api.log" -Pattern 'Started HospitalMisApplication' -Quiet){break}
        }
        if($i -ge 90){throw 'API timeout'}
        & "$bin/mysql.exe" "--defaults-file=$tmp/client.ini" hm_ui_test -e "INSERT INTO role(code,name) VALUES('PATIENT','Patient');"
        if($LASTEXITCODE){throw 'Seed failed'}
        & node "$tmp/portal.cjs"
        if($LASTEXITCODE){throw 'Browser test failed'}
        Copy-Item "$PSScriptRoot/cashier.cjs" -Destination $tmp
        $fixture = Get-Content "$PSScriptRoot/cashier-fixture.sql" -Raw
        & "$bin/mysql.exe" "--defaults-file=$tmp/client.ini" hm_ui_test -e $fixture
        if($LASTEXITCODE){throw 'Cashier seed failed'}
        & node "$tmp/cashier.cjs"
        if($LASTEXITCODE){throw 'Cashier test failed'}
        Copy-Item "$PSScriptRoot/reception.cjs" -Destination $tmp
        $fixture = Get-Content "$PSScriptRoot/reception-fixture.sql" -Raw
        & "$bin/mysql.exe" "--defaults-file=$tmp/client.ini" hm_ui_test -e $fixture
        if($LASTEXITCODE){throw 'Reception seed failed'}
        & node "$tmp/reception.cjs"
        if($LASTEXITCODE){throw 'Reception test failed'}
        Copy-Item "$PSScriptRoot/frontend.cjs" -Destination $tmp
        & node "$tmp/frontend.cjs"
        if($LASTEXITCODE){throw 'Frontend role checks failed'}
    }
} finally {
    Pop-Location
    foreach($key in $vars){[Environment]::SetEnvironmentVariable($key,$original[$key])}
    foreach($process in @($web,$api)){
        if($process -and !$process.HasExited){$process.Kill(); $process.WaitForExit()}
    }
    if($server -and !$server.HasExited){
        if($actual -and [IO.Path]::GetFullPath($actual).TrimEnd('\') -eq (Join-Path $tmp 'db')){
            & "$bin/mysqladmin.exe" "--defaults-file=$tmp/client.ini" shutdown
        }
        if(!$server.WaitForExit(8000)){$server.Kill(); $server.WaitForExit()}
    }
    if(Test-Path "$tmp/setup.sql"){Remove-Item -LiteralPath "$tmp/setup.sql","$tmp/client.ini" -ErrorAction SilentlyContinue}
    if($server -and $server.HasExited -and (Split-Path $tmp -Leaf) -match '^hospital-tests-[a-f0-9]{32}$' -and
        [IO.Path]::GetFullPath((Split-Path $tmp -Parent)).TrimEnd('\') -eq [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\')){
        Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
    }
}
