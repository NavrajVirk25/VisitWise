package ca.kpu.visitwise.nearby

import android.content.res.Resources
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.places.CareKind
import ca.kpu.visitwise.data.places.MedicalPlace
import ca.kpu.visitwise.data.repository.NearbyPlace
import ca.kpu.visitwise.databinding.ItemNearbyPlaceBinding
import com.google.android.material.color.MaterialColors
import java.text.NumberFormat
import kotlin.math.roundToInt

/** One card in the list: a place, and whether it is the one picked on the map. */
data class NearbyPlaceRow(val nearby: NearbyPlace, val isSelected: Boolean)

/**
 * Shows one card per place on [NearbyCareActivity]'s list: its name, kind, distance, address
 * and hours, with buttons to call it and to get directions.
 *
 * @param onPlaceClick Called when a card is tapped, to show the place on the map.
 * @param onDirectionsClick Called by a card's Directions button.
 * @param onCallClick Called by a card's Call button, with the place's phone number.
 */
class NearbyPlaceAdapter(
    private val onPlaceClick: (MedicalPlace) -> Unit,
    private val onDirectionsClick: (MedicalPlace) -> Unit,
    private val onCallClick: (MedicalPlace, String) -> Unit,
) : ListAdapter<NearbyPlaceRow, NearbyPlaceAdapter.PlaceViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlaceViewHolder {
        val binding = ItemNearbyPlaceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return PlaceViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PlaceViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /** Holds the views of one card so they are looked up once, not on every scroll. */
    inner class PlaceViewHolder(
        private val binding: ItemNearbyPlaceBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private val resources: Resources get() = binding.root.resources

        /** The card's border as the style draws it, restored when the card is no longer selected. */
        private val normalStrokeWidth = binding.root.strokeWidth

        fun bind(row: NearbyPlaceRow) {
            val place = row.nearby.place
            binding.textName.text = place.name
            binding.textKindDistance.text = resources.getString(
                R.string.nearby_kind_and_distance,
                resources.getString(kindText(place.kind)),
                distanceText(resources, row.nearby.distanceMetres),
            )
            binding.textEmergency.isVisible = place.hasEmergency
            binding.textAddress.isVisible = place.address != null
            binding.textAddress.text = place.address
            binding.textHours.isVisible = place.openingHours != null
            binding.textHours.text = place.openingHours?.let { resources.getString(R.string.nearby_hours, it) }

            val phone = place.phone
            binding.buttonCall.isVisible = phone != null
            binding.buttonCall.contentDescription = resources.getString(R.string.nearby_call_description, place.name)
            binding.buttonCall.setOnClickListener { if (phone != null) onCallClick(place, phone) }
            binding.buttonDirections.contentDescription =
                resources.getString(R.string.nearby_directions_description, place.name)
            binding.buttonDirections.setOnClickListener { onDirectionsClick(place) }

            binding.root.setOnClickListener { onPlaceClick(place) }
            showSelection(row.isSelected)
        }

        /**
         * Outlines the selected card in the primary colour, more thickly. The card is also
         * marked selected, so TalkBack says so too and colour is not the only sign.
         */
        private fun showSelection(isSelected: Boolean) {
            val card = binding.root
            card.isSelected = isSelected
            card.strokeColor = if (isSelected) {
                MaterialColors.getColor(card, androidx.appcompat.R.attr.colorPrimary)
            } else {
                card.context.getColor(R.color.card_stroke)
            }
            card.strokeWidth = if (isSelected) {
                resources.getDimensionPixelSize(R.dimen.nearby_selected_stroke)
            } else {
                normalStrokeWidth
            }
        }
    }

    /** Tells ListAdapter which cards are the same place and whether their content changed. */
    private object DiffCallback : DiffUtil.ItemCallback<NearbyPlaceRow>() {
        override fun areItemsTheSame(oldItem: NearbyPlaceRow, newItem: NearbyPlaceRow): Boolean =
            oldItem.nearby.place.id == newItem.nearby.place.id

        override fun areContentsTheSame(oldItem: NearbyPlaceRow, newItem: NearbyPlaceRow): Boolean = oldItem == newItem
    }
}

/** "Hospital", "Clinic" or "Doctor's office". */
@StringRes
fun kindText(kind: CareKind): Int = when (kind) {
    CareKind.HOSPITAL -> R.string.nearby_kind_hospital
    CareKind.CLINIC -> R.string.nearby_kind_clinic
    CareKind.DOCTOR -> R.string.nearby_kind_doctor
}

/** A distance as shown in the list: whole tens of metres under 1 km, else km to one decimal. */
sealed interface ShortDistance {
    data class Metres(val metres: Int) : ShortDistance

    data class Kilometres(val kilometres: Double) : ShortDistance
}

/**
 * Rounds [metres] for the list: "450 m" reads better than "447 m", and the straight-line
 * distance is only a guide to the walk or drive anyway.
 */
fun shortDistance(metres: Double): ShortDistance {
    val tens = (metres / TEN).roundToInt() * TEN.toInt()
    return if (tens < METRES_PER_KM) {
        ShortDistance.Metres(tens)
    } else {
        ShortDistance.Kilometres((metres / HUNDRED).roundToInt() / TEN)
    }
}

/** "450 m" or "1.2 km", with the decimal written the way the phone's language writes it. */
fun distanceText(resources: Resources, metres: Double): String =
    when (val distance = shortDistance(metres)) {
        is ShortDistance.Metres -> resources.getString(R.string.nearby_distance_metres, distance.metres)
        is ShortDistance.Kilometres -> {
            val number = NumberFormat.getNumberInstance().apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }
            resources.getString(R.string.nearby_distance_kilometres, number.format(distance.kilometres))
        }
    }

private const val TEN = 10.0
private const val HUNDRED = 100.0
private const val METRES_PER_KM = 1_000
