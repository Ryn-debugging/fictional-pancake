package com.mangaflow.app.core.util

/**
 * Case-insensitive natural alphanumeric comparator so page and chapter filenames such as
 * `page_1.jpg`, `page_2.jpg`, `page_10.jpg` sort in human numerical order rather than
 * lexicographical (`1, 10, 2`) order.
 */
object NaturalOrderComparator : Comparator<String> {

    override fun compare(left: String?, right: String?): Int {
        if (left === right) return 0
        if (left == null) return -1
        if (right == null) return 1

        var i = 0
        var j = 0
        val lenLeft = left.length
        val lenRight = right.length

        while (i < lenLeft && j < lenRight) {
            val chLeft = left[i]
            val chRight = right[j]

            if (chLeft.isDigit() && chRight.isDigit()) {
                // Skip leading zeros while remembering digit run length for tie-breaking
                var startLeft = i
                while (i < lenLeft && left[i] == '0') i++
                val sigStartLeft = i
                while (i < lenLeft && left[i].isDigit()) i++
                val sigLenLeft = i - sigStartLeft

                var startRight = j
                while (j < lenRight && right[j] == '0') j++
                val sigStartRight = j
                while (j < lenRight && right[j].isDigit()) j++
                val sigLenRight = j - sigStartRight

                if (sigLenLeft != sigLenRight) {
                    return sigLenLeft.compareTo(sigLenRight)
                }

                for (k in 0 until sigLenLeft) {
                    val diff = left[sigStartLeft + k].compareTo(right[sigStartRight + k])
                    if (diff != 0) return diff
                }

                // Equal numeric value (e.g., "01" vs "1"): fewer leading zeros comes later or deterministic order
                val totalDigitsLeft = i - startLeft
                val totalDigitsRight = j - startRight
                if (totalDigitsLeft != totalDigitsRight) {
                    return totalDigitsLeft.compareTo(totalDigitsRight)
                }
            } else {
                val lowerLeft = chLeft.lowercaseChar()
                val lowerRight = chRight.lowercaseChar()
                if (lowerLeft != lowerRight) {
                    return lowerLeft.compareTo(lowerRight)
                }
                i++
                j++
            }
        }

        return (lenLeft - i).compareTo(lenRight - j)
    }
}
