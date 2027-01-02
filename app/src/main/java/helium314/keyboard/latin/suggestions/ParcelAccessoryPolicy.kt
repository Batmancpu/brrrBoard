// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import java.util.Locale

/** Local recognition only. Numeric carrier overlap requires an explicit name and tracking label. */
object ParcelAccessoryPolicy {
    data class Parcel(val carrier: String, val url: String)
    private val ups = Regex("(?i)1Z[A-Z0-9]{16}")
    private val fedexNum = Regex("[0-9]{12}|[0-9]{15}|[0-9]{20}|[0-9]{22}")
    private val dhlNum = Regex("[0-9]{10}")
    private val bluedartNum = Regex("[0-9]{11}")
    private val delhiveryNum = Regex("[0-9]{10,15}")
    private val indiaPostNum = Regex("[A-Z]{2}[0-9]{9}IN")
    private val dtdcNum = Regex("[A-Z][0-9]{8,10}|[0-9]{9,11}")
    private val ekartNum = Regex("[A-Z0-9]{10,18}")
    private val labelled = Regex("(?i)^(UPS|FedEx|DHL(?: Express)?|Blue[ ]?Dart|Delhivery|India[ ]?Post|Ekart|DTDC)\\s+(?:tracking(?:\\s+(?:number|id|code))?|AWB|waybill)\\s*[:#-]?\\s*([A-Z0-9]{8,22})$")
    fun choose(text: String): Parcel? {
        if (text.length > 96) return null
        if (ups.matches(text)) return Parcel("UPS", "https://www.ups.com/track?tracknum=" + text.uppercase(Locale.ROOT))
        val match = labelled.matchEntire(text) ?: return null
        val carrier = match.groupValues[1].lowercase(Locale.ROOT).replace(" ", "")
        val number = match.groupValues[2].uppercase(Locale.ROOT)
        return when (carrier) {
            "ups" -> if (ups.matches(number)) Parcel("UPS", "https://www.ups.com/track?tracknum=$number") else null
            "fedex" -> if (fedexNum.matches(number))
                Parcel("FedEx", "https://www.fedex.com/apps/fedextrack/?action=track&tracknumbers=$number") else null
            "dhl", "dhlexpress" -> if (dhlNum.matches(number))
                Parcel("DHL", "https://www.dhl.com/in-en/home/tracking.html?tracking-id=$number") else null
            "bluedart" -> if (bluedartNum.matches(number))
                Parcel("Blue Dart", "https://www.bluedart.com/web/guest/trackdartresultthirdparty?trackFor=0&trackNo=$number") else null
            "delhivery" -> if (delhiveryNum.matches(number))
                Parcel("Delhivery", "https://www.delhivery.com/track/package/$number") else null
            "indiapost" -> if (indiaPostNum.matches(number))
                Parcel("India Post", "https://www.indiapost.gov.in/_layouts/15/dop.portal.tracking/trackconsignment.aspx") else null
            "ekart" -> if (ekartNum.matches(number))
                Parcel("Ekart", "https://ekartlogistics.com/shipmenttrack/$number") else null
            "dtdc" -> if (dtdcNum.matches(number))
                Parcel("DTDC", "https://www.dtdc.in/tracking.asp") else null
            else -> null
        }
    }
}
