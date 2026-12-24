/*-
 * #%L
 * Molecule Archive Suite (Mars) - core data storage and processing algorithms.
 * %%
 * Copyright (C) 2018 - 2026 Karl Duderstadt
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */

package de.mpg.biochem.mars.molecule;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonParser;

import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.table.MarsTable;

/**
 * A DNA with a table of the tracks on it. The positions of its ends are saved
 * as parameters. The start is where positions on the DNA are zero.
 */
public class DnaMolecule extends AbstractMolecule {

	// X1, Y1, X2 and Y2 of the ends.
	private static final String[] ENDS = { "Dna_Start_X1", "Dna_Start_Y1",
		"Dna_End_X2", "Dna_End_Y2" };

	// Names used up to version 1.1.0, in the same order.
	private static final String[] OLD_ENDS = { "Dna_Top_X1", "Dna_Top_Y1",
		"Dna_Bottom_X2", "Dna_Bottom_Y2" };

	public DnaMolecule() {
		super();
	}

	public DnaMolecule(JsonParser jParser) throws IOException {
		super(jParser);
	}

	public DnaMolecule(String UID) {
		super(UID);
	}

	public DnaMolecule(String UID, MarsTable dataTable) {
		super(UID, dataTable);
	}

	/**
	 * The DNA of a molecule, from its start to its end. Also reads the parameters
	 * of older archives, where the start was called top and the end bottom.
	 *
	 * @param molecule can be of any type.
	 * @return a new segment, or null if the molecule has no DNA.
	 */
	public static DNASegment getDNASegment(final Molecule molecule) {
		final DNASegment segment = getDNASegment(molecule, ENDS);
		return segment != null ? segment : getDNASegment(molecule, OLD_ENDS);
	}

	private static DNASegment getDNASegment(final Molecule molecule,
		final String[] names)
	{
		final double[] ends = new double[names.length];
		for (int i = 0; i < ends.length; i++) {
			// NaN if there is none.
			ends[i] = molecule.getParameter(names[i]);
			if (Double.isNaN(ends[i])) return null;
		}
		return new DNASegment(ends[0], ends[1], ends[2], ends[3]);
	}

	/**
	 * Sets the DNA of a molecule. The first end of the segment is the start. Any
	 * parameters with the names of older archives are removed, so that there is
	 * only one position.
	 */
	public static void setDNASegment(final Molecule molecule,
		final DNASegment segment)
	{
		final double[] ends = { segment.getX1(), segment.getY1(), segment.getX2(),
			segment.getY2() };
		for (int i = 0; i < ends.length; i++) {
			molecule.setParameter(ENDS[i], ends[i]);
			if (molecule.hasParameter(OLD_ENDS[i])) molecule.removeParameter(
				OLD_ENDS[i]);
		}
	}
}
