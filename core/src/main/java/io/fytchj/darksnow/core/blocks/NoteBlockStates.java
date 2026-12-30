package io.fytchj.darksnow.core.blocks;

import java.util.List;
import org.bukkit.Instrument;
import org.bukkit.Material;
import org.bukkit.Note;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.NoteBlock;

/**
 * Maps custom block ids onto unused vanilla note-block states.
 *
 * <p>Vanilla note blocks have 16 instruments x 25 notes x 2 powered states.
 * We only use {@code powered=false}, which gives 400 distinct states.</p>
 */
public final class NoteBlockStates {

    public static final int NOTES = 25;
    public static final int MAX_BLOCKS = 16 * NOTES;

    public static final List<Instrument> INSTRUMENTS = List.of(
            Instrument.PIANO,
            Instrument.BASS_DRUM,
            Instrument.SNARE_DRUM,
            Instrument.STICKS,
            Instrument.BASS_GUITAR,
            Instrument.FLUTE,
            Instrument.BELL,
            Instrument.GUITAR,
            Instrument.CHIME,
            Instrument.XYLOPHONE,
            Instrument.IRON_XYLOPHONE,
            Instrument.COW_BELL,
            Instrument.DIDGERIDOO,
            Instrument.BIT,
            Instrument.BANJO,
            Instrument.PLING
    );

    /**
     * Vanilla blockstate names for {@link #INSTRUMENTS} in the same order.
     */
    public static final List<String> STATE_NAMES = List.of(
            "harp",
            "basedrum",
            "snare",
            "hat",
            "bass",
            "flute",
            "bell",
            "guitar",
            "chime",
            "xylophone",
            "iron_xylophone",
            "cow_bell",
            "didgeridoo",
            "bit",
            "banjo",
            "pling"
    );

    private NoteBlockStates() {
    }

    public static boolean isValid(int index) {
        return index >= 0 && index < MAX_BLOCKS;
    }

    public static String stateKey(int index) {
        int instrument = index / NOTES;
        int note = index % NOTES;
        return "instrument=" + STATE_NAMES.get(instrument) + ",note=" + note + ",powered=false";
    }

    public static String vanillaStateKey(int instrument, int note, boolean powered) {
        return "instrument=" + STATE_NAMES.get(instrument) + ",note=" + note + ",powered=" + powered;
    }

    public static void apply(Block block, int index) {
        if (!isValid(index)) {
            return;
        }
        NoteBlock data = (NoteBlock) Material.NOTE_BLOCK.createBlockData();
        data.setInstrument(INSTRUMENTS.get(index / NOTES));
        data.setNote(new Note(index % NOTES));
        data.setPowered(false);
        block.setBlockData(data, false);
    }
}
