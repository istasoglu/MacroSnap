cd ~/CalorieApp
export JAVA_HOME="C:\\Users\\MONSTER\\AppData\\Local\\Programs\\Eclipse Adoptium\\jdk-17.0.17.10-hotspot"
~/.gradle/wrapper/dists/gradle-9.7.1-bin/*/gradle-9.7.1/bin/gradle.bat --console=plain "$@" 2>&1 | grep -v '^> Task' | tail -25
