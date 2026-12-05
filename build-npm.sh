#!/bin/bash
set -e

echo "Building production WebAssembly bundle..."
mise exec -- ./gradlew :demo-web:wasmJsBrowserDistribution --no-daemon

echo "Preparing npm package directory..."
mkdir -p npm-package
rm -rf npm-package/*.wasm npm-package/demo-web.js* npm-package/composeResources npm-package/index.html

# Copy build outputs
cp -r demo-web/build/dist/wasmJs/productionExecutable/* npm-package/

# Resolve package version from latest git tag (strip leading 'v' and pre-release suffix)
LATEST_TAG=$(git describe --tags --abbrev=0 2>/dev/null || echo "")
if [ -z "$LATEST_TAG" ] || [ "$LATEST_TAG" = "null" ]; then
  VERSION_NAME="1.2.0"
else
  VERSION_NAME="${LATEST_TAG#v}"
  VERSION_NAME="${VERSION_NAME%%-*}"
fi

npm --prefix npm-package pkg set version="$VERSION_NAME"

# Create .npmrc for publishing
cat <<EOF > npm-package/.npmrc
@JohNan:registry=https://npm.pkg.github.com
//npm.pkg.github.com/:_authToken=\${GH_TOKEN_PKG}
EOF

echo "NPM Package prepared under npm-package/ (version $VERSION_NAME)!"
