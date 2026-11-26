package com.example.ocr

import kotlin.math.abs
import kotlin.math.max

object OrderTextExtractor {

    private val recipientOrderLabelRegex = Regex(
        pattern = """(?i)\b(?:n[o0]\.?|nomor|nomer)?\s*pesanan\s*pener[i1l]ma\b"""
    )
    private val generalOrderLabelRegex = Regex(
        pattern = """(?i)\b(?:(?:n[o0]\.?|nomor|nomer|id)\s*(?:pesanan|order)|order\s*id|kode\s*(?:pesanan|pengambilan))\b"""
    )

    private val recipientWordRegex = Regex("""(?i)\bpener[i1l]ma\b""")
    private val phoneRegex = Regex("""^(?:\+?62|0)8\d{7,12}$""")
    private val timeRegex = Regex("""^\d{1,2}[:.]\d{2}(?:[:.]\d{2})?$""")
    private val dateRegex = Regex("""^\d{1,2}[/-]\d{1,2}[/-]\d{2,4}$""")
    private val currencyRegex = Regex("""(?i)^rp\.?\s*[\d.,]+$""")
    private val distanceRegex = Regex("""(?i)^\d+(?:[.,]\d+)?\s*(?:km|m)$""")

    private val hashtagCodeRegex = Regex("""#[A-Za-z0-9][A-Za-z0-9\-]{1,19}""")
    private val orderTokenRegex = Regex("""\b[A-Za-z0-9][A-Za-z0-9\-]{4,24}\b""")
    private val shortCodeRegex = Regex("""\b[A-Za-z0-9\-]{2,24}\b""")

    private val fieldLabelKeywords = setOf(
        "waktu", "tanggal", "metode", "pembayaran", "alamat",
        "catatan", "subtotal", "total", "ongkir", "diskon",
        "rincian", "restoran", "driver", "tunai", "shopeepay"
    )
    private val noiseWords = setOf(
        "shopeefood", "shopee", "driver", "penerima", "pesanan"
    )

    fun extract(
        rawLines: List<OcrLine>,
        imageWidth: Int,
        imageHeight: Int
    ): OrderExtractionResult {
        val sortedLines = rawLines
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy<OcrLine> { it.rect.top }.thenBy { it.rect.left })

        if (sortedLines.isEmpty()) {
            return OrderExtractionResult(
                bestOrderNumber = null,
                matchedLabel = null,
                confidence = MatchConfidence.NOT_FOUND,
                allCandidates = emptyList(),
                detectedLines = emptyList(),
                imageWidth = imageWidth,
                imageHeight = imageHeight
            )
        }

        var bestOrder: String? = null
        var bestLabel: String? = null
        var bestLineId: String? = null
        var bestScore = -1

        // Pass 1: Look for explicit anchor labels ("No Pesanan Penerima", "No Pesanan", "Order ID", etc.)
        for (line in sortedLines) {
            val text = line.text.trim()
            val recipientMatch = recipientOrderLabelRegex.find(text)
            val matchResult = recipientMatch ?: generalOrderLabelRegex.find(text) ?: continue
            val baseScore = if (recipientMatch != null) 100 else 80
            if (baseScore <= bestScore) continue

            val remainder = text.substring(matchResult.range.last + 1)
                .trimStart(' ', ':', '-', '=', '.', '>')
                .trim()

            val matched = extractOrderTokenFromValue(remainder)?.let { it to line.id }
                ?: findRightNeighbors(line, sortedLines).firstNotNullOfOrNull { neighbor ->
                    extractOrderTokenFromValue(neighbor.text)?.let { it to neighbor.id }
                }
                ?: findBelowNeighbors(line, sortedLines).firstNotNullOfOrNull { neighbor ->
                    extractOrderTokenFromValue(neighbor.text)?.let { it to neighbor.id }
                }

            if (matched != null) {
                bestOrder = matched.first
                bestLabel = matchResult.value.trim()
                bestLineId = matched.second
                bestScore = baseScore
            }
        }

        // Pass 2: Collect all plausible candidates from the entire screenshot
        val candidates = linkedSetOf<String>()
        if (bestOrder != null) {
            candidates.add(bestOrder)
        }

        val candidateLineIds = mutableSetOf<String>()
        var firstCandidateLineId: String? = null
        for (line in sortedLines) {
            val found = findAllCandidatesInText(line.text)
            if (found.isNotEmpty()) {
                if (firstCandidateLineId == null) {
                    firstCandidateLineId = line.id
                }
                candidates.addAll(found)
                candidateLineIds.add(line.id)
            }
        }

        val confidence = when {
            bestOrder != null -> MatchConfidence.EXACT_LABEL
            candidates.isNotEmpty() -> {
                bestOrder = candidates.first()
                bestLineId = firstCandidateLineId
                MatchConfidence.CANDIDATE_PATTERN
            }
            else -> MatchConfidence.NOT_FOUND
        }

        val annotatedLines = sortedLines.map { line ->
            line.copy(
                isOrderCandidate = line.id in candidateLineIds,
                isPrimaryMatch = line.id == bestLineId
            )
        }

        return OrderExtractionResult(
            bestOrderNumber = bestOrder,
            matchedLabel = bestLabel,
            confidence = confidence,
            allCandidates = candidates.toList(),
            detectedLines = annotatedLines,
            imageWidth = imageWidth,
            imageHeight = imageHeight
        )
    }

    private fun findRightNeighbors(anchor: OcrLine, allLines: List<OcrLine>): List<OcrLine> {
        val maxRowDelta = max(anchor.rect.height, 24) * 0.9f
        return allLines
            .filter { candidate ->
                candidate.id != anchor.id &&
                    candidate.rect.centerX > anchor.rect.centerX &&
                    candidate.rect.left >= anchor.rect.left &&
                    abs(candidate.rect.centerY - anchor.rect.centerY) <= maxRowDelta &&
                    !isPureFieldLabel(candidate.text)
            }
            .sortedBy { it.rect.left }
    }

    private fun findBelowNeighbors(anchor: OcrLine, allLines: List<OcrLine>): List<OcrLine> {
        val maxVerticalGap = max(anchor.rect.height, 24) * 2.8f
        return allLines
            .filter { candidate ->
                val verticalGap = candidate.rect.top - anchor.rect.bottom
                candidate.id != anchor.id &&
                    candidate.rect.top >= anchor.rect.top &&
                    verticalGap in -10..maxVerticalGap.toInt() &&
                    abs(candidate.rect.centerX - anchor.rect.centerX) <= max(anchor.rect.width, candidate.rect.width) * 1.4f &&
                    !isPureFieldLabel(candidate.text)
            }
            .sortedBy { it.rect.top }
    }

    private fun extractOrderTokenFromValue(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || isNoiseToken(trimmed)) return null

        // Hashtag codes like #F-123 or #1234
        hashtagCodeRegex.find(trimmed)?.value?.trim()?.let { clean ->
            if (clean.any { it.isDigit() }) return clean
        }

        // Standard alphanumeric tokens (e.g., 2411188X9K2M1P, SF-2411181234, 17829304129384)
        orderTokenRegex.findAll(trimmed).map { it.value }.firstOrNull { token ->
            !isNoiseToken(token) &&
                !phoneRegex.matches(token) &&
                token.any { it.isDigit() }
        }?.let { return it }

        // Short numeric/alphanumeric code next to a label (e.g., "42" or "1234")
        return shortCodeRegex.findAll(trimmed).map { it.value }.firstOrNull { token ->
            token.any { it.isDigit() } &&
                !isNoiseToken(token) &&
                !phoneRegex.matches(token)
        }
    }

    private fun findAllCandidatesInText(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()

        return buildList {
            hashtagCodeRegex.findAll(trimmed).forEach { match ->
                val token = match.value
                if (token.any { it.isDigit() } && !isNoiseToken(token)) {
                    add(token)
                }
            }
            orderTokenRegex.findAll(trimmed).forEach { match ->
                val token = match.value
                if (isStrongOrderCandidate(token)) {
                    add(token)
                }
            }
        }.distinct()
    }

    private fun isStrongOrderCandidate(token: String): Boolean {
        if (isNoiseToken(token) || phoneRegex.matches(token)) return false

        val digits = token.count { it.isDigit() }
        val letters = token.count { it.isLetter() }
        val hasUppercase = token.any { it.isUpperCase() }

        return when {
            digits >= 10 && letters == 0 -> true
            token.length in 8..24 && digits >= 4 && hasUppercase -> true
            token.contains('-') && digits >= 4 && letters >= 1 -> true
            else -> false
        }
    }

    private fun isPureFieldLabel(text: String): Boolean {
        val lower = text.trim().lowercase()
        return fieldLabelKeywords.any { lower == it || lower.startsWith("$it:") } ||
            recipientWordRegex.matches(lower)
    }

    private fun isNoiseToken(token: String): Boolean {
        return timeRegex.matches(token) ||
            dateRegex.matches(token) ||
            currencyRegex.matches(token) ||
            distanceRegex.matches(token) ||
            token.lowercase() in noiseWords
    }
}
