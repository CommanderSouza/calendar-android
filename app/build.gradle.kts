plugins {
    alias(libs.plugins.android.application)
    id("io.github.takahirom.roborazzi")
}

// The release key lives outside the repo and the cloud: ~/.secrets/calendar-android.jks, its
// password in calendar-android.pass. Without them, release builds come out unsigned.
val secrets = File(System.getProperty("user.home"), ".secrets")
val releaseKey = File(secrets, "calendar-android.jks")
val releasePassword = File(secrets, "calendar-android.pass")

base {
    archivesName = "calendar"
}

kotlin {
    jvmToolchain(21)
}

android {
	namespace = "ws.xsoh.etar"
	testNamespace = "com.android.calendar.tests"
	compileSdk = 37

	defaultConfig {
		minSdk = 30
		targetSdk = 37
		versionCode = project.property("VERSION_CODE").toString().toInt()
		versionName = project.property("VERSION_NAME").toString()
		applicationId = project.property("APP_ID").toString()
		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
	}

	signingConfigs {
		if (releaseKey.exists() && releasePassword.exists()) {
			create("release") {
				storeFile = releaseKey
				storePassword = releasePassword.readText().trim()
				keyAlias = "calendar"
				keyPassword = storePassword
			}
		}
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
			resValue("string", "search_authority", defaultConfig.applicationId + ".CalendarRecentSuggestionsProvider")
			signingConfig = signingConfigs.findByName("release")
		}

		debug {
			// Installs beside the release, never over it.
			applicationIdSuffix = ".debug"
			resValue("string", "search_authority", defaultConfig.applicationId + ".debug.CalendarRecentSuggestionsProvider")
		}
	}

	buildFeatures {
        buildConfig = true
		viewBinding = true
		resValues = true
	}

	testOptions {
		unitTests {
			// Robolectric draws the screenshot tests with the app's own resources.
			isIncludeAndroidResources = true
			all {
				it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
				it.maxHeapSize = "2g"
			}
		}
	}

	lint {
		lintConfig = file("lint.xml")
		// TODO: Resolve lint errors due to 363aa9c237a33e9e1a40bdfd9039dcaaa855a5a0
		abortOnError = false
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true

		sourceCompatibility(JavaVersion.VERSION_21)
		targetCompatibility(JavaVersion.VERSION_21)
	}

	useLibrary("android.test.base")
	useLibrary("android.test.mock")

	dependenciesInfo {
		includeInApk = false
	}

	androidResources {
		generateLocaleConfig = true
	}

}

dependencies {

	// Core
	implementation(libs.androidx.core)
	implementation(libs.androidx.preference)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.constraintlayout)
	implementation(libs.google.android.material)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.concurrent.futures)
    testImplementation(libs.junit)
	testImplementation(libs.androidx.test.runner)
	// Screenshot tests of the main screens (src/test/screenshots), drawn on the JVM.
	testImplementation("org.robolectric:robolectric:4.18.1")
	testImplementation("io.github.takahirom.roborazzi:roborazzi:1.83.0")
	androidTestImplementation(libs.androidx.test.runner)

	coreLibraryDesugaring(libs.android.tools.desugar)

	// Coroutines
	implementation(libs.kotlinx.coroutines.android)

	// https://mvnrepository.com/artifact/org.dmfs/lib-recur
	implementation(libs.dmfs.lib.recur)

	// lifecycle
	implementation(libs.androidx.lifecycle.livedata)
}
