{
  description = "Komorebi Android development environment";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs = { nixpkgs, ... }:
    let
      systems = [ "aarch64-darwin" "x86_64-darwin" "aarch64-linux" "x86_64-linux" ];
      forAllSystems = nixpkgs.lib.genAttrs systems;
    in {
      devShells = forAllSystems (system:
        let
          pkgs = import nixpkgs {
            inherit system;
            config = {
              allowUnfree = true;
              android_sdk.accept_license = true;
            };
          };
          android = pkgs.androidenv.composeAndroidPackages {
            cmdLineToolsVersion = "latest";
            platformToolsVersion = "37.0.1";
            # AGP also requires 36.0.0 for release desugaring; the SDK is read-only.
            buildToolsVersions = [ "36.0.0" "37.0.0" ];
            platformVersions = [ "36" "37" ];
            includeCmake = true;
            cmakeVersions = [ "3.31.6" ];
            includeNDK = true;
            ndkVersion = "28.2.13676358";
            abiVersions = [ "armeabi-v7a" "arm64-v8a" "x86_64" ];
          };
          androidSdk = android.androidsdk.overrideAttrs (old: {
            postInstall = (old.postInstall or "") + ''
              # AGP scans both paths as separate packages. Keep only side-by-side NDKs.
              rm "$out/libexec/android-sdk/ndk-bundle"
            '';
          });
        in {
          default = pkgs.mkShell {
            packages = with pkgs; [
              androidSdk
              cacert
              git
              jdk21
              nodejs
              pnpm
              pkg-config
            ];

            ANDROID_HOME = "${androidSdk}/libexec/android-sdk";

            shellHook = ''
              # Keep an inherited system SDK from conflicting with this project's SDK.
              unset ANDROID_SDK_ROOT
              export JAVA_HOME="${pkgs.jdk21}"
              export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/cmake/3.31.6/bin:$PATH"
            '';
          };
        });
    };
}
