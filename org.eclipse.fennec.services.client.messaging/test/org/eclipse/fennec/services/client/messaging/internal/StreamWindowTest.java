/********************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Data In Motion Consulting - initial implementation
 ********************************************************************/
package org.eclipse.fennec.services.client.messaging.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.fennec.services.client.messaging.internal.StreamWindow.Share;
import org.junit.jupiter.api.Test;

/** The streams of one connection share a number of unread values. */
class StreamWindowTest {

	private final StreamWindow window = new StreamWindow();

	@Test
	void eachStreamGetsHalfOfWhatIsLeftAndAtLeastOne() {
		List<Integer> sizes = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			sizes.add(window.share("link", 16).size());
		}
		assertThat(sizes).containsExactly(8, 4, 2, 1, 1, 1);
		assertThat(window.share("another link", 16).size()).isEqualTo(8);
	}

	@Test
	void anEndedStreamGivesItsShareBackOnce() {
		Share first = window.share("link", 16);
		window.share("link", 16);
		first.close();
		first.close();
		assertThat(window.share("link", 16).size()).isEqualTo(6);
	}

	@Test
	void withoutALimitThereIsNoShare() {
		assertThat(window.share("link", 0).size()).isZero();
	}
}
