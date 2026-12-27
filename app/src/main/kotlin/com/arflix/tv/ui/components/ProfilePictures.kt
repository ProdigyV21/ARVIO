package com.arflix.tv.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.arflix.tv.R
import com.arflix.tv.data.model.Profile

/** A picture made for ARVIO: it fills its tile. [base] is its background, [glow] the light it gives. */
internal class ProfilePicture(@DrawableRes val drawable: Int, base: Long, glow: Long) {
    val base = Color(base)
    val glow = Color(glow)
}

internal enum class ProfilePictureGroup(val ids: List<Int>) {
    HEROES((85..100).toList()),
    ANIMALS((101..116).toList()),
    KIDS((117..132).toList())
}

/**
 * The pictures offered when choosing one, ids 85 and up. The id is stored on the profile and synced,
 * so an id never changes meaning; the web app has the same table in web/lib/avatars.ts. The icons
 * 1-84 of [AvatarRegistry] are no longer offered but still drawn for profiles that have one.
 */
internal object ProfilePictures {
    private val byId: Map<Int, ProfilePicture> = mapOf(
        85 to ProfilePicture(R.drawable.avatar_85, 0xFFA6561E, 0xFFC26523), // Detective
        86 to ProfilePicture(R.drawable.avatar_86, 0xFF143762, 0xFF276BBF), // Astronaut
        87 to ProfilePicture(R.drawable.avatar_87, 0xFF14394E, 0xFF2F85B7), // Sea captain
        88 to ProfilePicture(R.drawable.avatar_88, 0xFF5B0E18, 0xFFC71F34), // Vampire
        89 to ProfilePicture(R.drawable.avatar_89, 0xFF9A441E, 0xFFC05525), // Outlaw
        90 to ProfilePicture(R.drawable.avatar_90, 0xFF66A187, 0xFF46C18B), // Robot
        91 to ProfilePicture(R.drawable.avatar_91, 0xFF523286, 0xFF6539AC), // Wizard
        92 to ProfilePicture(R.drawable.avatar_92, 0xFFB23644, 0xFFB23644), // Boxer
        93 to ProfilePicture(R.drawable.avatar_93, 0xFF3E596F, 0xFF3979AC), // Knight
        94 to ProfilePicture(R.drawable.avatar_94, 0xFF952C74, 0xFFB1348A), // Disco singer
        95 to ProfilePicture(R.drawable.avatar_95, 0xFF4B5E26, 0xFF85AC39), // Explorer
        96 to ProfilePicture(R.drawable.avatar_96, 0xFFE5A61F, 0xFFE5A61F), // Jewel thief
        97 to ProfilePicture(R.drawable.avatar_97, 0xFF6F1413, 0xFFC42322), // Samurai
        98 to ProfilePicture(R.drawable.avatar_98, 0xFF104799, 0xFF1761CF), // Punk drummer
        99 to ProfilePicture(R.drawable.avatar_99, 0xFFE69974, 0xFFE08052), // Film director
        100 to ProfilePicture(R.drawable.avatar_100, 0xFF113A29, 0xFF34B17D), // Swamp monster
        101 to ProfilePicture(R.drawable.avatar_101, 0xFF126772, 0xFF1FB3C6), // Fox
        102 to ProfilePicture(R.drawable.avatar_102, 0xFFF0B625, 0xFFE8B22D), // Cat
        103 to ProfilePicture(R.drawable.avatar_103, 0xFF432544, 0xFFA839AC), // Owl
        104 to ProfilePicture(R.drawable.avatar_104, 0xFF2481BD, 0xFF2584C1), // Retriever
        105 to ProfilePicture(R.drawable.avatar_105, 0xFF1B7A50, 0xFF2ABC7B), // Tiger
        106 to ProfilePicture(R.drawable.avatar_106, 0xFFDE4747, 0xFFDE4747), // Panda
        107 to ProfilePicture(R.drawable.avatar_107, 0xFF122C4A, 0xFF2D6EB9), // Octopus
        108 to ProfilePicture(R.drawable.avatar_108, 0xFFAD4C1B, 0xFFC7571F), // Bear
        109 to ProfilePicture(R.drawable.avatar_109, 0xFF98246A, 0xFFBA2C81), // Rabbit
        110 to ProfilePicture(R.drawable.avatar_110, 0xFFA0CBDD, 0xFF66AECC), // Penguin
        111 to ProfilePicture(R.drawable.avatar_111, 0xFF462768, 0xFF7039AC), // Lion
        112 to ProfilePicture(R.drawable.avatar_112, 0xFF76A83F, 0xFF76AD3A), // Raccoon
        113 to ProfilePicture(R.drawable.avatar_113, 0xFFE13974, 0xFFE13974), // Frog
        114 to ProfilePicture(R.drawable.avatar_114, 0xFF4B667B, 0xFF397AAC), // Wolf
        115 to ProfilePicture(R.drawable.avatar_115, 0xFF9064B5, 0xFF9153C6), // Koala
        116 to ProfilePicture(R.drawable.avatar_116, 0xFFF29037, 0xFFEA903F), // Crocodile
        117 to ProfilePicture(R.drawable.avatar_117, 0xFFF6CB77, 0xFFEBB347), // Teddy bear
        118 to ProfilePicture(R.drawable.avatar_118, 0xFFD19EE2, 0xFFB562D0), // Dragon
        119 to ProfilePicture(R.drawable.avatar_119, 0xFF54B0E3, 0xFF50AEE2), // Unicorn
        120 to ProfilePicture(R.drawable.avatar_120, 0xFF6BD0A6, 0xFF64CEA2), // Dinosaur
        121 to ProfilePicture(R.drawable.avatar_121, 0xFF0F2748, 0xFF2867BE), // Moon
        122 to ProfilePicture(R.drawable.avatar_122, 0xFF5F3889, 0xFF7139AC), // Ghost
        123 to ProfilePicture(R.drawable.avatar_123, 0xFF91D074, 0xFF86CC66), // Ladybird
        124 to ProfilePicture(R.drawable.avatar_124, 0xFF4BC5C3, 0xFF4BC5C3), // Duckling
        125 to ProfilePicture(R.drawable.avatar_125, 0xFFB22528, 0xFFBE272B), // Block robot
        126 to ProfilePicture(R.drawable.avatar_126, 0xFFF27478, 0xFFEB474D), // Seahorse
        127 to ProfilePicture(R.drawable.avatar_127, 0xFFF2944A, 0xFFEB8F47), // Hedgehog
        128 to ProfilePicture(R.drawable.avatar_128, 0xFFA9D45A, 0xFFA9D45A), // Alien
        129 to ProfilePicture(R.drawable.avatar_129, 0xFFEC679A, 0xFFE84A87), // Elephant
        130 to ProfilePicture(R.drawable.avatar_130, 0xFF7CB8DD, 0xFF5DA7D5), // Bumblebee
        131 to ProfilePicture(R.drawable.avatar_131, 0xFFA52027, 0xFFC0252D), // Popcorn
        132 to ProfilePicture(R.drawable.avatar_132, 0xFF39B9C3, 0xFF39B9C3), // Snow fox
    )

    operator fun get(id: Int): ProfilePicture? = byId[id]

    fun groupOf(id: Int): ProfilePictureGroup? = ProfilePictureGroup.entries.firstOrNull { id in it.ids }

    /** The coloured light behind a profile: its picture's, its letter's, or a calm blue for a photo. */
    fun glowOf(avatarId: Int, letterColor: Long, hasPhoto: Boolean): Color = when {
        hasPhoto -> PHOTO_GLOW
        avatarId <= 0 -> lit(Color(letterColor))
        else -> byId[avatarId]?.glow ?: lit(AvatarRegistry.gradientColors(avatarId).second)
    }

    fun glowOf(profile: Profile): Color = glowOf(profile.avatarId, profile.avatarColor, profile.avatarImageVersion > 0L)

    /** The hue of [color], bright enough to show as light on black. */
    private fun lit(color: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        if (hsv[1] < 0.12f) return PHOTO_GLOW
        return Color.hsv(hsv[0].coerceIn(0f, 359.9f), hsv[1].coerceIn(0.45f, 0.85f), hsv[2].coerceAtLeast(0.7f))
    }

    private val PHOTO_GLOW = Color(0xFF3B6FB5)
}
