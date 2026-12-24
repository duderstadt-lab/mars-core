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

package de.mpg.biochem.mars.image;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

public class DNASegmentTest {

	/** A DNA of 40 pixels starting at 100, 100. */
	private static DNASegment dna(final double angle) {
		final double radians = Math.toRadians(angle);
		return new DNASegment(100, 100, 100 + 40 * Math.cos(radians), 100 + 40 *
			Math.sin(radians));
	}

	@Test
	void distanceAndPositionDoNotDependOnAngle() {
		for (double angle = 0; angle < 360; angle += 5) {
			final DNASegment dna = dna(angle);
			assertEquals(0, Math.IEEEremainder(dna.getAngle() - angle, 360), 1e-9);
			final double dx = Math.cos(Math.toRadians(angle));
			final double dy = Math.sin(Math.toRadians(angle));
			// 10 pixels along, 3 to the side.
			final double x = 100 + 10 * dx - 3 * dy, y = 100 + 10 * dy + 3 * dx;
			assertEquals(3, dna.getDistance(x, y), 1e-9);
			assertEquals(250, dna.getPositionOnDNA(x, y, 1000), 1e-6);
			// 3 beyond the first end, 4 to the side.
			assertEquals(5, dna.getDistance(100 - 3 * dx - 4 * dy, 100 - 3 * dy + 4 *
				dx), 1e-9);
		}
	}
}
