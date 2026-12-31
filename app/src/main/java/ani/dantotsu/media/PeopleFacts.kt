package ani.dantotsu.media

import android.content.Context
import ani.dantotsu.R

fun Character.facts(context: Context): List<BioFact> = buildList {
    age?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let {
        add(BioFact(context.getString(R.string.age), it))
    }
    dateOfBirth?.toStringOrEmpty()?.takeIf { it.isNotBlank() && it != "??" }?.let {
        add(BioFact(context.getString(R.string.birthday), it))
    }
    gender?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let {
        add(BioFact(context.getString(R.string.gender), it))
    }
    bloodType?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let {
        add(BioFact(context.getString(R.string.blood_type), it))
    }
    height?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.height), it))
    }
}

fun Author.facts(context: Context): List<BioFact> = buildList {
    age?.let { add(BioFact(context.getString(R.string.age), it.toString())) }
    AnilistBioParser.formatYearsActive(yearsActive) { start ->
        context.getString(R.string.years_active_present, start)
    }?.let { add(BioFact(context.getString(R.string.years_active), it)) }
    dateOfBirth?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.birthday), it))
    }
    dateOfDeath?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.date_of_death), it))
    }
    gender?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.gender), it))
    }
    bloodType?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.blood_type), it))
    }
    height?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.height), it))
    }
    homeTown?.takeIf { it.isNotBlank() }?.let {
        add(BioFact(context.getString(R.string.hometown), it))
    }
    primaryOccupations?.takeIf { it.isNotEmpty() }?.let {
        add(BioFact(context.getString(R.string.occupations), it.joinToString(", ")))
    }
}
