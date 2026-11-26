package com.example.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.Adler32

/**
 * Encodes and decodes Android binary formats:
 * - Binary XML (AXML) for APK AndroidManifest.xml
 * - Minimal Android Resource Table (resources.arsc)
 * - Minimal Dalvik Executable (classes.dex)
 * - AAB Protobuf BundleConfig.pb, resources.pb, and XmlNode manifest
 */
object AndroidBinaryEncoder {

    private const val RES_XML_TYPE = 0x0003
    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200
    private const val RES_TABLE_TYPE_TYPE = 0x0201
    private const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_NAMESPACE_TYPE = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE = 0x0103

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    // Standard Android attribute resource IDs
    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_ICON = 0x01010002
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_EXPORTED = 0x01010010
    private const val ATTR_SCREEN_ORIENTATION = 0x0101001e
    private const val ATTR_MIN_SDK = 0x0101020c
    private const val ATTR_TARGET_SDK = 0x01010270
    private const val ATTR_VERSION_CODE = 0x0101021b
    private const val ATTR_VERSION_NAME = 0x0101021c
    private const val ATTR_USES_CLEARTEXT = 0x010104ec

    private const val TYPE_REFERENCE = 0x01
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_BOOLEAN = 0x12

    data class ManifestConfig(
        val packageName: String,
        val appName: String,
        val versionCode: Int,
        val versionName: String,
        val screenOrientationCode: Int, // -1 unspecified, 1 portrait, 0 landscape
        val minSdk: Int = 24,
        val targetSdk: Int = 35
    )

    data class DecodedManifest(
        val packageName: String? = null,
        val versionName: String? = null,
        val versionCode: Int? = null,
        val appLabel: String? = null,
        val minSdk: Int? = null,
        val targetSdk: Int? = null,
        val permissions: List<String> = emptyList(),
        val activities: List<String> = emptyList()
    )

    fun encodeBinaryManifest(config: ManifestConfig): ByteArray {
        val strings = mutableListOf<String>()
        val resIds = mutableListOf<Int>()

        fun addAttrString(name: String, resId: Int): Int {
            val idx = strings.indexOf(name)
            if (idx >= 0) return idx
            strings.add(name)
            while (resIds.size < strings.size - 1) resIds.add(0)
            resIds.add(resId)
            return strings.size - 1
        }

        fun addString(value: String): Int {
            val idx = strings.indexOf(value)
            if (idx >= 0) return idx
            strings.add(value)
            return strings.size - 1
        }

        // Attribute names MUST come first to align with ResourceMap
        val sLabel = addAttrString("label", ATTR_LABEL)
        val sIcon = addAttrString("icon", ATTR_ICON)
        val sName = addAttrString("name", ATTR_NAME)
        val sExported = addAttrString("exported", ATTR_EXPORTED)
        val sScreenOrientation = addAttrString("screenOrientation", ATTR_SCREEN_ORIENTATION)
        val sMinSdk = addAttrString("minSdkVersion", ATTR_MIN_SDK)
        val sVersionCode = addAttrString("versionCode", ATTR_VERSION_CODE)
        val sVersionName = addAttrString("versionName", ATTR_VERSION_NAME)
        val sTargetSdk = addAttrString("targetSdkVersion", ATTR_TARGET_SDK)
        val sCleartext = addAttrString("usesCleartextTraffic", ATTR_USES_CLEARTEXT)

        val sAndroid = addString("android")
        val sAndroidNs = addString(ANDROID_NS)
        val sManifest = addString("manifest")
        val sPackage = addString("package")
        val sPkgVal = addString(config.packageName)
        val sVerNameVal = addString(config.versionName)
        val sUsesSdk = addString("uses-sdk")
        val sUsesPerm = addString("uses-permission")
        val sPermInternet = addString("android.permission.INTERNET")
        val sPermNetState = addString("android.permission.ACCESS_NETWORK_STATE")
        val sApplication = addString("application")
        val sAppLabel = addString(config.appName)
        val sActivity = addString("activity")
        val sActivityClass = addString("${config.packageName}.WebAppActivity")
        val sIntentFilter = addString("intent-filter")
        val sAction = addString("action")
        val sActionMain = addString("android.intent.action.MAIN")
        val sCategory = addString("category")
        val sCatLauncher = addString("android.intent.category.LAUNCHER")

        val body = ByteArrayOutputStream()
        var line = 1

        // Start Namespace
        body.write(xmlNamespaceChunk(RES_XML_START_NAMESPACE_TYPE, line++, sAndroid, sAndroidNs))

        // <manifest package="..." android:versionCode="..." android:versionName="...">
        body.write(
            xmlStartElement(
                line++,
                -1,
                sManifest,
                listOf(
                    Attr(-1, sPackage, sPkgVal, TYPE_STRING, sPkgVal),
                    Attr(sAndroidNs, sVersionCode, -1, TYPE_INT_DEC, config.versionCode),
                    Attr(sAndroidNs, sVersionName, sVerNameVal, TYPE_STRING, sVerNameVal)
                )
            )
        )

        // <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
        body.write(
            xmlStartElement(
                line++,
                -1,
                sUsesSdk,
                listOf(
                    Attr(sAndroidNs, sMinSdk, -1, TYPE_INT_DEC, config.minSdk),
                    Attr(sAndroidNs, sTargetSdk, -1, TYPE_INT_DEC, config.targetSdk)
                )
            )
        )
        body.write(xmlEndElement(line++, -1, sUsesSdk))

        // <uses-permission android:name="android.permission.INTERNET" />
        body.write(
            xmlStartElement(
                line++,
                -1,
                sUsesPerm,
                listOf(Attr(sAndroidNs, sName, sPermInternet, TYPE_STRING, sPermInternet))
            )
        )
        body.write(xmlEndElement(line++, -1, sUsesPerm))

        // <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
        body.write(
            xmlStartElement(
                line++,
                -1,
                sUsesPerm,
                listOf(Attr(sAndroidNs, sName, sPermNetState, TYPE_STRING, sPermNetState))
            )
        )
        body.write(xmlEndElement(line++, -1, sUsesPerm))

        // <application android:label="@string/app_name" android:icon="@mipmap/ic_launcher" android:usesCleartextTraffic="true">
        body.write(
            xmlStartElement(
                line++,
                -1,
                sApplication,
                listOf(
                    Attr(sAndroidNs, sLabel, sAppLabel, TYPE_STRING, sAppLabel),
                    Attr(sAndroidNs, sIcon, -1, TYPE_REFERENCE, 0x7F020000),
                    Attr(sAndroidNs, sCleartext, -1, TYPE_INT_BOOLEAN, -1)
                )
            )
        )

        // <activity android:name=".WebAppActivity" android:exported="true" android:screenOrientation="...">
        body.write(
            xmlStartElement(
                line++,
                -1,
                sActivity,
                listOf(
                    Attr(sAndroidNs, sName, sActivityClass, TYPE_STRING, sActivityClass),
                    Attr(sAndroidNs, sExported, -1, TYPE_INT_BOOLEAN, -1),
                    Attr(sAndroidNs, sScreenOrientation, -1, TYPE_INT_DEC, config.screenOrientationCode)
                )
            )
        )

        // <intent-filter>
        body.write(xmlStartElement(line++, -1, sIntentFilter, emptyList()))
        body.write(
            xmlStartElement(
                line++,
                -1,
                sAction,
                listOf(Attr(sAndroidNs, sName, sActionMain, TYPE_STRING, sActionMain))
            )
        )
        body.write(xmlEndElement(line++, -1, sAction))
        body.write(
            xmlStartElement(
                line++,
                -1,
                sCategory,
                listOf(Attr(sAndroidNs, sName, sCatLauncher, TYPE_STRING, sCatLauncher))
            )
        )
        body.write(xmlEndElement(line++, -1, sCategory))
        body.write(xmlEndElement(line++, -1, sIntentFilter))

        body.write(xmlEndElement(line++, -1, sActivity))
        body.write(xmlEndElement(line++, -1, sApplication))
        body.write(xmlEndElement(line++, -1, sManifest))
        body.write(xmlNamespaceChunk(RES_XML_END_NAMESPACE_TYPE, line, sAndroid, sAndroidNs))

        val stringPool = encodeStringPool(strings, utf8 = true)
        val resMap = encodeResourceMap(resIds)
        val bodyBytes = body.toByteArray()
        val totalSize = 8 + stringPool.size + resMap.size + bodyBytes.size

        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_TYPE.toShort())
            putShort(8)
            putInt(totalSize)
            put(stringPool)
            put(resMap)
            put(bodyBytes)
        }.array()
    }

    /**
     * Decodes a Binary AXML AndroidManifest.xml (both our generated ones and third-party APKs).
     */
    fun decodeBinaryManifest(bytes: ByteArray): DecodedManifest? {
        if (bytes.size < 16) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = buf.short.toInt() and 0xFFFF
        if (rootType != RES_XML_TYPE) return null
        val rootHeaderSize = buf.short.toInt() and 0xFFFF
        buf.int // totalSize
        buf.position(rootHeaderSize)

        var strings: List<String> = emptyList()
        var packageName: String? = null
        var versionName: String? = null
        var versionCode: Int? = null
        var appLabel: String? = null
        var minSdk: Int? = null
        var targetSdk: Int? = null
        val permissions = mutableListOf<String>()
        val activities = mutableListOf<String>()

        while (buf.remaining() >= 8) {
            val chunkStart = buf.position()
            val type = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int
            if (chunkSize < 8 || chunkStart + chunkSize > bytes.size) break

            when (type) {
                RES_STRING_POOL_TYPE -> {
                    strings = decodeStringPool(bytes, chunkStart, chunkSize)
                }
                RES_XML_START_ELEMENT_TYPE -> {
                    buf.position(chunkStart + 16)
                    buf.int // nsIdx
                    val nameIdx = buf.int
                    val attrStart = buf.short.toInt() and 0xFFFF
                    val attrSize = buf.short.toInt() and 0xFFFF
                    val attrCount = buf.short.toInt() and 0xFFFF
                    val tagName = strings.getOrNull(nameIdx) ?: ""

                    val attrsPos = chunkStart + 16 + attrStart
                    for (i in 0 until attrCount) {
                        val p = attrsPos + i * attrSize
                        if (p + 20 > bytes.size) break
                        buf.position(p)
                        buf.int // attrNs
                        val attrNameIdx = buf.int
                        val rawValIdx = buf.int
                        buf.short // size
                        buf.get() // res0
                        val dataType = buf.get().toInt() and 0xFF
                        val data = buf.int
                        val attrName = strings.getOrNull(attrNameIdx) ?: ""
                        val strVal = when {
                            dataType == TYPE_STRING -> strings.getOrNull(data)
                            rawValIdx >= 0 -> strings.getOrNull(rawValIdx)
                            else -> null
                        }
                        when (tagName) {
                            "manifest" -> when (attrName) {
                                "package" -> packageName = strVal
                                "versionName" -> versionName = strVal ?: data.toString()
                                "versionCode" -> versionCode = data
                            }
                            "uses-sdk" -> when (attrName) {
                                "minSdkVersion" -> minSdk = strVal?.toIntOrNull() ?: data
                                "targetSdkVersion" -> targetSdk = strVal?.toIntOrNull() ?: data
                            }
                            "uses-permission" -> if (attrName == "name" && strVal != null) {
                                permissions.add(strVal)
                            }
                            "application" -> if (attrName == "label" && strVal != null) {
                                appLabel = strVal
                            }
                            "activity" -> if (attrName == "name" && strVal != null) {
                                activities.add(strVal)
                            }
                        }
                    }
                }
            }
            buf.position(chunkStart + chunkSize)
        }

        return DecodedManifest(
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            appLabel = appLabel,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = permissions.distinct(),
            activities = activities.distinct()
        )
    }

    /**
     * Generates a valid minimal resources.arsc table with:
     * - 0x7F010000: string/app_name
     * - 0x7F020000: mipmap/ic_launcher -> "res/mipmap-xxhdpi-v4/ic_launcher.png"
     */
    fun encodeResourcesArsc(packageName: String, appName: String): ByteArray {
        val valuePool = encodeStringPool(
            listOf(appName, "res/mipmap-xxhdpi-v4/ic_launcher.png"),
            utf8 = true
        )
        val typeStrings = encodeStringPool(listOf("string", "mipmap"), utf8 = false)
        val keyStrings = encodeStringPool(listOf("app_name", "ic_launcher"), utf8 = false)

        val stringSpec = encodeTypeSpec(id = 1, entryCount = 1)
        val stringType = encodeResType(
            id = 1,
            entryOffsets = intArrayOf(0),
            entries = listOf(encodeResEntry(keyIndex = 0, dataType = TYPE_STRING, data = 0))
        )

        val mipmapSpec = encodeTypeSpec(id = 2, entryCount = 1)
        val mipmapType = encodeResType(
            id = 2,
            entryOffsets = intArrayOf(0),
            entries = listOf(encodeResEntry(keyIndex = 1, dataType = TYPE_STRING, data = 1))
        )

        val pkgHeaderSize = 288
        val pkgBody = ByteArrayOutputStream().apply {
            write(typeStrings)
            write(keyStrings)
            write(stringSpec)
            write(stringType)
            write(mipmapSpec)
            write(mipmapType)
        }.toByteArray()
        val pkgSize = pkgHeaderSize + pkgBody.size

        val pkgBuf = ByteBuffer.allocate(pkgSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_TABLE_PACKAGE_TYPE.toShort())
            putShort(pkgHeaderSize.toShort())
            putInt(pkgSize)
            putInt(0x7F)
            val nameBytes = packageName.toByteArray(StandardCharsets.UTF_16LE)
            val nameField = ByteArray(256)
            System.arraycopy(nameBytes, 0, nameField, 0, minOf(nameBytes.size, 254))
            put(nameField)
            putInt(pkgHeaderSize) // typeStrings offset
            putInt(2) // lastPublicType
            putInt(pkgHeaderSize + typeStrings.size) // keyStrings offset
            putInt(2) // lastPublicKey
            putInt(0) // typeIdOffset
            put(pkgBody)
        }.array()

        val tableSize = 12 + valuePool.size + pkgBuf.size
        return ByteBuffer.allocate(tableSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_TABLE_TYPE.toShort())
            putShort(12)
            putInt(tableSize)
            putInt(1) // packageCount
            put(valuePool)
            put(pkgBuf)
        }.array()
    }

    /**
     * Generates a structurally valid Dalvik Executable (classes.dex, version 035)
     * with valid SHA-1 signature and Adler-32 checksum.
     */
    fun encodeMinimalDex(packageName: String): ByteArray {
        val classDesc = "L${packageName.replace('.', '/')}/WebAppActivity;"
        val strings = listOf(
            "Landroid/app/Activity;",
            classDesc,
            "WebAppActivity.kt"
        ).sorted()

        val stringData = ByteArrayOutputStream()
        val stringOffsets = IntArray(strings.size)
        val headerSize = 0x70
        val stringIdsOff = headerSize
        val stringIdsSize = strings.size * 4
        val typeIdsOff = stringIdsOff + stringIdsSize
        val typeIdsSize = 2 * 4
        val classDefsOff = typeIdsOff + typeIdsSize
        val classDefsSize = 32
        val dataOff = classDefsOff + classDefsSize

        strings.forEachIndexed { idx, s ->
            stringOffsets[idx] = dataOff + stringData.size()
            val utf8 = s.toByteArray(StandardCharsets.UTF_8)
            writeUleb128(stringData, utf8.size)
            stringData.write(utf8)
            stringData.write(0)
        }
        while ((dataOff + stringData.size()) % 4 != 0) stringData.write(0)

        val mapOff = dataOff + stringData.size()
        val mapBytes = encodeDexMapList(
            stringIdsOff = stringIdsOff,
            stringCount = strings.size,
            typeIdsOff = typeIdsOff,
            typeCount = 2,
            classDefsOff = classDefsOff,
            dataOff = dataOff,
            mapOff = mapOff
        )

        val fileSize = mapOff + mapBytes.size
        val dex = ByteBuffer.allocate(fileSize).order(ByteOrder.LITTLE_ENDIAN)

        // Magic: dex\n035\0
        dex.put(byteArrayOf(0x64, 0x65, 0x78, 0x0A, 0x30, 0x33, 0x35, 0x00))
        dex.putInt(0) // checksum placeholder (offset 8)
        dex.put(ByteArray(20)) // SHA-1 placeholder (offset 12)
        dex.putInt(fileSize) // file_size
        dex.putInt(headerSize) // header_size
        dex.putInt(0x12345678) // endian_tag
        dex.putInt(0); dex.putInt(0) // link
        dex.putInt(mapOff) // map_off
        dex.putInt(strings.size); dex.putInt(stringIdsOff) // string_ids
        dex.putInt(2); dex.putInt(typeIdsOff) // type_ids
        dex.putInt(0); dex.putInt(0) // proto_ids
        dex.putInt(0); dex.putInt(0) // field_ids
        dex.putInt(0); dex.putInt(0) // method_ids
        dex.putInt(1); dex.putInt(classDefsOff) // class_defs
        dex.putInt(fileSize - dataOff); dex.putInt(dataOff) // data

        // string_ids
        stringOffsets.forEach { dex.putInt(it) }

        // type_ids: 0 -> superclass, 1 -> WebAppActivity
        val superIdx = strings.indexOf("Landroid/app/Activity;")
        val selfIdx = strings.indexOf(classDesc)
        val srcIdx = strings.indexOf("WebAppActivity.kt")
        dex.putInt(superIdx)
        dex.putInt(selfIdx)

        // class_def_item (32 bytes)
        dex.putInt(1) // class_idx (type 1)
        dex.putInt(0x0001) // ACC_PUBLIC
        dex.putInt(0) // superclass_idx (type 0)
        dex.putInt(0) // interfaces_off
        dex.putInt(srcIdx) // source_file_idx
        dex.putInt(0) // annotations_off
        dex.putInt(0) // class_data_off
        dex.putInt(0) // static_values_off

        dex.put(stringData.toByteArray())
        dex.put(mapBytes)

        val bytes = dex.array()
        // Compute SHA-1 from byte 32..end
        val sha1 = MessageDigest.getInstance("SHA-1").apply {
            update(bytes, 32, bytes.size - 32)
        }.digest()
        System.arraycopy(sha1, 0, bytes, 12, 20)

        // Compute Adler32 from byte 12..end
        val adler = Adler32().apply { update(bytes, 12, bytes.size - 12) }.value.toInt()
        ByteBuffer.wrap(bytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(adler)
        return bytes
    }

    /**
     * Generates a valid Protobuf BundleConfig.pb for .aab packages.
     */
    fun encodeBundleConfigPb(): ByteArray {
        val versionField = protoString(1, "1.15.6")
        val bundletool = protoBytes(1, versionField)
        val splitAbi = protoBytes(1, protoVarintField(1, 2) + protoVarintField(2, 1))
        val splitDensity = protoBytes(1, protoVarintField(1, 3) + protoVarintField(2, 1))
        val splitLang = protoBytes(1, protoVarintField(1, 4) + protoVarintField(2, 1))
        val splitsConfig = splitAbi + splitDensity + splitLang
        val optimizations = protoBytes(2, splitsConfig)
        return bundletool + optimizations
    }

    /**
     * Generates an Android Protobuf XmlNode manifest for base/manifest/AndroidManifest.xml in .aab.
     */
    fun encodeProtoManifest(config: ManifestConfig): ByteArray {
        fun attr(ns: String, name: String, value: String): ByteArray {
            val out = ByteArrayOutputStream()
            if (ns.isNotEmpty()) out.write(protoString(1, ns))
            out.write(protoString(2, name))
            out.write(protoString(4, value))
            return out.toByteArray()
        }

        fun element(
            name: String,
            attrs: List<ByteArray> = emptyList(),
            children: List<ByteArray> = emptyList(),
            nsDecls: List<ByteArray> = emptyList()
        ): ByteArray {
            val el = ByteArrayOutputStream()
            nsDecls.forEach { el.write(protoBytes(1, it)) }
            el.write(protoString(3, name))
            attrs.forEach { el.write(protoBytes(4, it)) }
            children.forEach { el.write(protoBytes(5, it)) }
            return protoBytes(1, el.toByteArray())
        }

        val nsDecl = protoString(1, "android") + protoString(2, ANDROID_NS)
        val usesSdk = element(
            "uses-sdk",
            attrs = listOf(
                attr(ANDROID_NS, "minSdkVersion", config.minSdk.toString()),
                attr(ANDROID_NS, "targetSdkVersion", config.targetSdk.toString())
            )
        )
        val perm1 = element("uses-permission", attrs = listOf(attr(ANDROID_NS, "name", "android.permission.INTERNET")))
        val perm2 = element("uses-permission", attrs = listOf(attr(ANDROID_NS, "name", "android.permission.ACCESS_NETWORK_STATE")))
        val intentFilter = element(
            "intent-filter",
            children = listOf(
                element("action", attrs = listOf(attr(ANDROID_NS, "name", "android.intent.action.MAIN"))),
                element("category", attrs = listOf(attr(ANDROID_NS, "name", "android.intent.category.LAUNCHER")))
            )
        )
        val activity = element(
            "activity",
            attrs = listOf(
                attr(ANDROID_NS, "name", "${config.packageName}.WebAppActivity"),
                attr(ANDROID_NS, "exported", "true")
            ),
            children = listOf(intentFilter)
        )
        val application = element(
            "application",
            attrs = listOf(
                attr(ANDROID_NS, "label", config.appName),
                attr(ANDROID_NS, "icon", "@mipmap/ic_launcher")
            ),
            children = listOf(activity)
        )
        return element(
            "manifest",
            nsDecls = listOf(nsDecl),
            attrs = listOf(
                attr("", "package", config.packageName),
                attr(ANDROID_NS, "versionCode", config.versionCode.toString()),
                attr(ANDROID_NS, "versionName", config.versionName)
            ),
            children = listOf(usesSdk, perm1, perm2, application)
        )
    }

    /**
     * Generates a minimal Protobuf ResourceTable (base/resources.pb) for .aab.
     */
    fun encodeProtoResourcesPb(packageName: String): ByteArray {
        val pkg = protoBytes(1, protoVarintField(1, 0x7F)) + protoString(2, packageName)
        return protoBytes(2, pkg)
    }

    // ---- Internal Helpers ----
    private data class Attr(
        val nsIdx: Int,
        val nameIdx: Int,
        val rawValueIdx: Int,
        val dataType: Int,
        val data: Int
    )

    private fun xmlNamespaceChunk(type: Int, line: Int, prefixIdx: Int, uriIdx: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(type.toShort())
            putShort(16)
            putInt(24)
            putInt(line)
            putInt(-1)
            putInt(prefixIdx)
            putInt(uriIdx)
        }.array()

    private fun xmlStartElement(line: Int, nsIdx: Int, nameIdx: Int, attrs: List<Attr>): ByteArray {
        val size = 36 + attrs.size * 20
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_START_ELEMENT_TYPE.toShort())
            putShort(16)
            putInt(size)
            putInt(line)
            putInt(-1)
            putInt(nsIdx)
            putInt(nameIdx)
            putShort(20) // attributeStart
            putShort(20) // attributeSize
            putShort(attrs.size.toShort())
            putShort(0) // idIndex
            putShort(0) // classIndex
            putShort(0) // styleIndex
            for (a in attrs) {
                putInt(a.nsIdx)
                putInt(a.nameIdx)
                putInt(a.rawValueIdx)
                putShort(8)
                put(0)
                put(a.dataType.toByte())
                putInt(a.data)
            }
        }.array()
    }

    private fun xmlEndElement(line: Int, nsIdx: Int, nameIdx: Int): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_END_ELEMENT_TYPE.toShort())
            putShort(16)
            putInt(24)
            putInt(line)
            putInt(-1)
            putInt(nsIdx)
            putInt(nameIdx)
        }.array()

    private fun encodeResourceMap(resIds: List<Int>): ByteArray {
        val size = 8 + resIds.size * 4
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_XML_RESOURCE_MAP_TYPE.toShort())
            putShort(8)
            putInt(size)
            resIds.forEach { putInt(it) }
        }.array()
    }

    private fun encodeStringPool(strings: List<String>, utf8: Boolean): ByteArray {
        val strData = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        strings.forEachIndexed { idx, s ->
            offsets[idx] = strData.size()
            if (utf8) {
                val bytes = s.toByteArray(StandardCharsets.UTF_8)
                writeLen8(strData, s.length)
                writeLen8(strData, bytes.size)
                strData.write(bytes)
                strData.write(0)
            } else {
                val chars = s.toByteArray(StandardCharsets.UTF_16LE)
                writeLen16(strData, s.length)
                strData.write(chars)
                strData.write(0); strData.write(0)
            }
        }
        while (strData.size() % 4 != 0) strData.write(0)

        val headerSize = 28
        val stringsStart = headerSize + strings.size * 4
        val totalSize = stringsStart + strData.size()
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_STRING_POOL_TYPE.toShort())
            putShort(headerSize.toShort())
            putInt(totalSize)
            putInt(strings.size)
            putInt(0) // styleCount
            putInt(if (utf8) 0x00000100 else 0)
            putInt(stringsStart)
            putInt(0) // stylesStart
            offsets.forEach { putInt(it) }
            put(strData.toByteArray())
        }.array()
    }

    private fun decodeStringPool(bytes: ByteArray, start: Int, size: Int): List<String> {
        val buf = ByteBuffer.wrap(bytes, start, size).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(start + 8)
        val stringCount = buf.int
        buf.int // styleCount
        val flags = buf.int
        val stringsStart = buf.int
        buf.int // stylesStart
        val isUtf8 = (flags and 0x100) != 0
        val offsets = IntArray(stringCount) { buf.int }
        val poolBase = start + stringsStart
        return offsets.map { off ->
            var p = poolBase + off
            if (p >= bytes.size) "" else if (isUtf8) {
                val c1 = bytes[p++].toInt() and 0xFF
                if ((c1 and 0x80) != 0 && p < bytes.size) p++
                val b1 = bytes[p++].toInt() and 0xFF
                val byteLen = if ((b1 and 0x80) != 0 && p < bytes.size) ((b1 and 0x7F) shl 8) or (bytes[p++].toInt() and 0xFF) else b1
                val safeLen = byteLen.coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                String(bytes, p, safeLen, StandardCharsets.UTF_8)
            } else {
                val lo = bytes[p++].toInt() and 0xFF
                val hi = bytes[p++].toInt() and 0xFF
                val charLen = (hi shl 8) or lo
                val byteLen = (charLen * 2).coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                String(bytes, p, byteLen, StandardCharsets.UTF_16LE)
            }
        }
    }

    private fun encodeTypeSpec(id: Int, entryCount: Int): ByteArray {
        val headerSize = 16
        val size = headerSize + entryCount * 4
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_TABLE_TYPE_SPEC_TYPE.toShort())
            putShort(headerSize.toShort())
            putInt(size)
            put(id.toByte()); put(0); putShort(0)
            putInt(entryCount)
            repeat(entryCount) { putInt(0) }
        }.array()
    }

    private fun encodeResType(id: Int, entryOffsets: IntArray, entries: List<ByteArray>): ByteArray {
        val configSize = 64
        val headerSize = 20 + configSize
        val entriesStart = headerSize + entryOffsets.size * 4
        val entriesBytes = ByteArrayOutputStream().apply { entries.forEach { write(it) } }.toByteArray()
        val totalSize = entriesStart + entriesBytes.size
        return ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(RES_TABLE_TYPE_TYPE.toShort())
            putShort(headerSize.toShort())
            putInt(totalSize)
            put(id.toByte()); put(0); putShort(0)
            putInt(entryOffsets.size)
            putInt(entriesStart)
            putInt(configSize)
            put(ByteArray(configSize - 4))
            entryOffsets.forEach { putInt(it) }
            put(entriesBytes)
        }.array()
    }

    private fun encodeResEntry(keyIndex: Int, dataType: Int, data: Int): ByteArray =
        ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(8) // entry size
            putShort(0) // flags
            putInt(keyIndex)
            putShort(8) // Res_value size
            put(0)
            put(dataType.toByte())
            putInt(data)
        }.array()

    private fun encodeDexMapList(
        stringIdsOff: Int,
        stringCount: Int,
        typeIdsOff: Int,
        typeCount: Int,
        classDefsOff: Int,
        dataOff: Int,
        mapOff: Int
    ): ByteArray {
        val items = listOf(
            Triple(0x0000, 1, 0),
            Triple(0x0001, stringCount, stringIdsOff),
            Triple(0x0002, typeCount, typeIdsOff),
            Triple(0x0006, 1, classDefsOff),
            Triple(0x2002, stringCount, dataOff),
            Triple(0x1000, 1, mapOff)
        )
        return ByteBuffer.allocate(4 + items.size * 12).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(items.size)
            for ((type, count, off) in items) {
                putShort(type.toShort())
                putShort(0)
                putInt(count)
                putInt(off)
            }
        }.array()
    }

    private fun writeLen8(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7F) {
            out.write(((len ushr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len)
        }
    }

    private fun writeLen16(out: ByteArrayOutputStream, len: Int) {
        out.write(len and 0xFF)
        out.write((len ushr 8) and 0xFF)
    }

    private fun writeUleb128(out: ByteArrayOutputStream, value: Int) {
        var v = value
        do {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            out.write(b)
        } while (v != 0)
    }

    private fun protoVarint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return out.toByteArray()
            }
            out.write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
    }

    private fun protoVarintField(field: Int, value: Long): ByteArray =
        protoVarint(((field shl 3) or 0).toLong()) + protoVarint(value)

    private fun protoBytes(field: Int, data: ByteArray): ByteArray =
        protoVarint(((field shl 3) or 2).toLong()) + protoVarint(data.size.toLong()) + data

    private fun protoString(field: Int, s: String): ByteArray =
        protoBytes(field, s.toByteArray(StandardCharsets.UTF_8))
}
