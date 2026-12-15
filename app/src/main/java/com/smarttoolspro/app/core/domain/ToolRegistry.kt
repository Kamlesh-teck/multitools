package com.smarttoolspro.app.core.domain

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

enum class ToolCategory(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val accentColor: Color
) {
    PDF("pdf", "PDF Tools", Icons.Rounded.PictureAsPdf, Color(0xFFE53935)),
    SCANNER("scanner", "Document Scanner", Icons.Rounded.DocumentScanner, Color(0xFF1E88E5)),
    IMAGE("image", "Image Editor", Icons.Rounded.Image, Color(0xFF8E24AA)),
    TEXT("text", "Text & Docs", Icons.Rounded.Description, Color(0xFF00897B)),
    FILES("files", "File Manager", Icons.Rounded.Folder, Color(0xFFFB8C00)),
    AUDIO("audio", "Audio Tools", Icons.Rounded.AudioFile, Color(0xFFD81B60)),
    VIDEO("video", "Video Tools", Icons.Rounded.VideoLibrary, Color(0xFF3949AB)),
    UTILITIES("utilities", "Calculators & Daily", Icons.Rounded.Calculate, Color(0xFF00ACC1))
}

data class ToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ToolCategory,
    val icon: ImageVector
)

object ToolRegistry {

    val allTools: List<ToolItem> = listOf(
        // 1. UNIFIED PDF SUITE (15-in-1)
        ToolItem(
            "pdf_viewer",
            "PDF Studio (15-in-1)",
            "View, merge, split, compress, lock, sign & convert PDFs",
            ToolCategory.PDF,
            Icons.Rounded.PictureAsPdf
        ),

        // 2. UNIFIED DOCUMENT SCANNER (13-in-1)
        ToolItem(
            "scan_hd",
            "Document Scanner (13-in-1)",
            "HD scan, auto/manual crop, enhance, OCR, QR, ID & PDF",
            ToolCategory.SCANNER,
            Icons.Rounded.DocumentScanner
        ),

        // 3. UNIFIED IMAGE EDITOR (14-in-1)
        ToolItem(
            "img_editor",
            "Image Editor (14-in-1)",
            "Crop, resize, filters, BG remover, passport, collage & text",
            ToolCategory.IMAGE,
            Icons.Rounded.Image
        ),

        // 4. UNIFIED TEXT & CODE STUDIO (16-in-1)
        ToolItem(
            "txt_editor",
            "Text & Code Studio (16-in-1)",
            "Text, code, HTML, JSON, Markdown, diff, TTS & notes",
            ToolCategory.TEXT,
            Icons.Rounded.Description
        ),

        // 5. UNIFIED FILE MANAGER (12-in-1)
        ToolItem(
            "file_manager",
            "File Manager (12-in-1)",
            "Browse folders, ZIP/Unzip, batch rename, duplicates & storage",
            ToolCategory.FILES,
            Icons.Rounded.FolderOpen
        ),

        // 6. UNIFIED AUDIO STUDIO (10-in-1)
        ToolItem(
            "aud_recorder",
            "Audio Studio (10-in-1)",
            "Record, play, cut, trim, merge, convert, ringtone & speed",
            ToolCategory.AUDIO,
            Icons.Rounded.AudioFile
        ),

        // 7. VIDEO TOOLS (10 - Alag-alag)
        ToolItem("vid_player", "Video Player", "Media3 player with controls", ToolCategory.VIDEO, Icons.Rounded.SmartDisplay),
        ToolItem("vid_cutter", "Video Cutter", "Cut clips from video", ToolCategory.VIDEO, Icons.Rounded.ContentCut),
        ToolItem("vid_trimmer", "Video Trimmer", "Trim video timeline", ToolCategory.VIDEO, Icons.Rounded.MovieCreation),
        ToolItem("vid_to_mp3", "Video to Audio", "Extract audio track", ToolCategory.VIDEO, Icons.Rounded.Audiotrack),
        ToolItem("vid_compressor", "Video Compressor", "Shrink video file size", ToolCategory.VIDEO, Icons.Rounded.Compress),
        ToolItem("vid_to_gif", "Video to GIF", "Convert clip to animated GIF", ToolCategory.VIDEO, Icons.Rounded.Gif),
        ToolItem("vid_info", "Video Information", "Inspect codec, FPS & bitrate", ToolCategory.VIDEO, Icons.Rounded.Info),
        ToolItem("vid_frame", "Video Frame Extractor", "Save high-res video frames", ToolCategory.VIDEO, Icons.Rounded.BurstMode),
        ToolItem("vid_resolution", "Video Resolution Converter", "Scale to 1080p, 720p, 480p", ToolCategory.VIDEO, Icons.Rounded.AspectRatio),
        ToolItem("vid_audio_extract", "Audio Extractor", "Save raw audio stream", ToolCategory.VIDEO, Icons.Rounded.MusicNote),

        // 8. CALCULATOR, MATHEMATICS & DAILY UTILITIES (9 - Alag-alag)
        ToolItem("util_basic_calc", "Basic Calculator", "Standard arithmetic calculator", ToolCategory.UTILITIES, Icons.Rounded.Calculate),
        ToolItem("util_sci_calc", "Scientific Calculator", "Trig, log, power & roots", ToolCategory.UTILITIES, Icons.Rounded.Functions),
        ToolItem("util_age_calc", "Age Calculator", "Exact age & birthday countdown", ToolCategory.UTILITIES, Icons.Rounded.Cake),
        ToolItem("util_percent_calc", "Percentage Calculator", "Discounts, GST & % change", ToolCategory.UTILITIES, Icons.Rounded.Percent),
        ToolItem("util_date_diff", "Date Difference", "Days, weeks & weekdays between dates", ToolCategory.UTILITIES, Icons.Rounded.DateRange),
        ToolItem("util_dictionary", "Dictionary", "Definitions, phonetics & examples", ToolCategory.UTILITIES, Icons.Rounded.MenuBook),
        ToolItem("util_translator", "Translator", "Translate across 11 languages", ToolCategory.UTILITIES, Icons.Rounded.Translate),
        ToolItem("util_todo", "To-Do List", "Persistent task & priority manager", ToolCategory.UTILITIES, Icons.Rounded.Checklist),
        ToolItem("util_password", "Password Generator", "Cryptographic secure passwords", ToolCategory.UTILITIES, Icons.Rounded.Password)
    )

    fun byId(id: String): ToolItem? = allTools.firstOrNull { it.id == id }
    fun byCategory(category: ToolCategory): List<ToolItem> = allTools.filter { it.category == category }
}
