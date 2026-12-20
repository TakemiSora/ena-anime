# Source from Bash in this Fedora PRoot checkout.
dev="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/.android-dev"
export JAVA_HOME="$dev/jdk" ANDROID_HOME="$dev/sdk" GRADLE_USER_HOME="$dev/cache"
export PATH="$JAVA_HOME/bin:$dev/gradle-8.11.1/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/35.0.0:$PATH"
unset dev
