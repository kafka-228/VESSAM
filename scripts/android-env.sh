#!/usr/bin/env bash
# Source this file before running Gradle in Codex Cloud.
export VESSAM_ANDROID_TOOLS="${VESSAM_ANDROID_TOOLS:-/workspace/android-tools}"
export JAVA_HOME="$VESSAM_ANDROID_TOOLS/jdk17"
export ANDROID_HOME="$VESSAM_ANDROID_TOOLS/sdk"
export ANDROID_USER_HOME="$VESSAM_ANDROID_TOOLS/android-user"
export GRADLE_USER_HOME="$VESSAM_ANDROID_TOOLS/gradle-user"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/19.0/bin:$ANDROID_HOME/platform-tools:$PATH"

# Java tools need explicit proxy settings and the Cloud system trust store.
vessam_java_options=$(python3 - <<'PY'
import os
from urllib.parse import urlsplit

options = []
for protocol in ("http", "https"):
    proxy = os.environ.get(f"{protocol}_proxy") or os.environ.get(f"{protocol.upper()}_PROXY")
    if proxy:
        endpoint = urlsplit(proxy)
        options.extend((f"-D{protocol}.proxyHost={endpoint.hostname}",
                        f"-D{protocol}.proxyPort={endpoint.port or 80}"))
trust_store = "/etc/ssl/certs/java/cacerts"
if os.path.isfile(trust_store):
    options.append(f"-Djavax.net.ssl.trustStore={trust_store}")
print(" ".join(options))
PY
)
if [[ -n "$vessam_java_options" ]]; then
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }$vessam_java_options"
fi
unset vessam_java_options
