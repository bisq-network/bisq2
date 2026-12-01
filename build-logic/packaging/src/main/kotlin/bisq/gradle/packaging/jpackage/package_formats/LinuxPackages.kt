package bisq.gradle.packaging.jpackage.package_formats

import java.nio.file.Path
import java.util.*

class LinuxPackages(
        private val resourcesPath: Path,
        private val appName: String,
        private val licenseFilePath: Path
) : JPackagePackageFormatConfigs {
    override val packageFormats = setOf(PackageFormat.DEB, PackageFormat.RPM)

    private val iconPath: String
        get() = resourcesPath.resolve("icon.png").toAbsolutePath().toString()

    override val appImageArguments: List<String>
        get() = listOf("--icon", iconPath)

    override fun createArgumentsForJPackage(packageFormat: PackageFormat): List<String> {
        val arguments = mutableListOf(
                "--icon",
                iconPath,

                "--linux-package-name", appName.lowercase(Locale.ROOT).replace(" ", ""),
                "--linux-app-release", "1",

                "--linux-menu-group", "Network",
                "--linux-shortcut",

                "--linux-deb-maintainer",
                "noreply@bisq.network",

                // Installed as the licence of the package (the copyright file of the DEB). Not passed for the DMG and
                // the Windows installer, which would show it as an agreement to accept.
                "--license-file",
                licenseFilePath.toAbsolutePath().toString(),
        )

        if (packageFormat == PackageFormat.DEB) {
            arguments.add("--linux-deb-maintainer")
            arguments.add("noreply@bisq.network")
        }

        if (packageFormat == PackageFormat.RPM) {
            arguments.add("--linux-rpm-license-type")
            arguments.add("AGPLv3")
        }

        return arguments
    }
}
