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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import de.mpg.biochem.mars.image.DNASegment;

public class DnaMoleculeTest {

	private static final String[] OLD = { "Dna_Top_X1", "Dna_Top_Y1",
		"Dna_Bottom_X2", "Dna_Bottom_Y2" };
	private static final String[] NEW = { "Dna_Start_X1", "Dna_Start_Y1",
		"Dna_End_X2", "Dna_End_Y2" };

	private static DnaMolecule molecule(final String[] names,
		final double first)
	{
		final DnaMolecule molecule = new DnaMolecule("m");
		for (int i = 0; i < 4; i++)
			molecule.setParameter(names[i], first + i);
		return molecule;
	}

	private static void check(final double first, final DNASegment dna) {
		assertNotNull(dna);
		assertEquals(first, dna.getX1());
		assertEquals(first + 1, dna.getY1());
		assertEquals(first + 2, dna.getX2());
		assertEquals(first + 3, dna.getY2());
	}

	@Test
	void readsOldAndNewNames() {
		check(10, DnaMolecule.getDNASegment(molecule(OLD, 10)));
		check(20, DnaMolecule.getDNASegment(molecule(NEW, 20)));
	}

	@Test
	void hasNoDnaWithoutAllParameters() {
		assertNull(DnaMolecule.getDNASegment(new DnaMolecule("m")));
		for (String[] names : new String[][] { OLD, NEW }) {
			final DnaMolecule molecule = molecule(names, 10);
			molecule.removeParameter(names[2]);
			assertNull(DnaMolecule.getDNASegment(molecule));
		}
	}

	@Test
	void writesNewNamesOnly() {
		final DnaMolecule molecule = molecule(OLD, 10);
		DnaMolecule.setDNASegment(molecule, new DNASegment(30, 31, 32, 33));
		for (int i = 0; i < 4; i++) {
			assertFalse(molecule.hasParameter(OLD[i]));
			assertEquals(30 + i, molecule.getParameter(NEW[i]));
		}
		check(30, DnaMolecule.getDNASegment(molecule));
	}
}
