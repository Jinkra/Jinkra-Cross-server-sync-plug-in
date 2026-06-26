@echo off
REM Jinkra-ServiceSyncEnhanced 编译脚本 (Windows)

setlocal enabledelayedexpansion

cd /d "C:\Users\duban\Desktop\A\ServerSync_Enhanced"

echo ========== Jinkra-ServiceSyncEnhanced 编译脚本 ==========
echo.

REM 清理旧的编译文件
echo 清理旧文件...
if exist out rmdir /s /q out
mkdir out

REM 编译
echo 开始编译...

set CLASSPATH=lib\*

REM 查找所有 Java 文件
setlocal enabledelayedexpansion
set FILES=
for /r src %%F in (*.java) do set FILES=!FILES! "%%F"

javac -d out -cp "%CLASSPATH%" -encoding UTF-8 -source 1.8 -target 1.8 !FILES!

if errorlevel 1 (
    echo 编译失败！
    exit /b 1
)

echo 编译成功！

REM 复制资源文件
echo 复制资源文件...
copy plugin.yml out\
copy config.yml out\

REM 打包 JAR
echo 正在打包 JAR...

if not exist dist mkdir dist

cd out

jar cf ..\dist\Jinkra-ServiceSyncEnhanced-2.0.0.jar *

cd ..

echo.
echo ========== 编译完成 ==========
echo 输出文件: dist\Jinkra-ServiceSyncEnhanced-2.0.0.jar
echo.

pause
