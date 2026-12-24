package com.ni6hant.storage_analyzer.ui

import com.ni6hant.storage_analyzer.core.model.SourceType

fun sourceLabel(type: SourceType): String = when (type) {
    SourceType.SAF -> "Folder access (SAF)"
    SourceType.MEDIA_STORE -> "Indexed media (MediaStore)"
    SourceType.ALL_FILES -> "All files access"
}
