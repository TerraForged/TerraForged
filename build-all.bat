echo off

echo Clearing Old Resources...
rmdir /s /q jars
rmdir /s /q generated\resources\

echo Generating Resources...
call gradlew :NeoForge:runData

echo Building Mod Jars...
call gradlew clean build

echo Collecting Mod Jars...
mkdir jars
xcopy /s /d /y build\libs\ jars

echo Done!
explorer jars