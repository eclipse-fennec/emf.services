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
package org.eclipse.fennec.services.broker.core.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.eclipse.fennec.services.Diagnostic;
import org.eclipse.fennec.services.broker.core.DdsrDiagnostics;

/**
 * One change of the registry: it is saved, or it did not happen.
 *
 * <p>Every step that changes something says at once how it is taken back.
 * If the save fails, or the change is left without one, by a return or an
 * exception, the steps are taken back in reverse order, so everything is
 * at the place it had. That matters: references in the snapshot are
 * positions.
 *
 * <p>What cannot be taken back, or is not worth it, waits for the save
 * with {@link #onceSaved}: the lookup index, a file that is not needed any
 * more. Nobody sees the index meanwhile, the write lock is held from the
 * first step to the last.
 *
 * <pre>
 * try (Change change = state.change()) {
 * 	change.remove(registry.getCatalog(), entry);
 * 	Diagnostic saved = change.save();
 * 	...
 * }
 * </pre>
 */
final class Change implements AutoCloseable {

	private final BrokerState state;

	private final Deque<Runnable> undo = new ArrayDeque<>();

	private final List<Runnable> onceSaved = new ArrayList<>();

	private boolean saved;

	Change(BrokerState state) {
		this.state = state;
	}

	/** How the step just made is taken back. */
	void undo(Runnable step) {
		undo.push(step);
	}

	/** What is done when the change is saved, in the order it was said. */
	void onceSaved(Runnable step) {
		onceSaved.add(step);
	}

	/** Appends an element; one the list has already stays where it is. */
	<T> void add(List<T> list, T element) {
		if (list.contains(element)) {
			return;
		}
		list.add(element);
		undo(() -> list.remove(element));
	}

	/** Removes an element, to be put back at its position. */
	<T> void remove(List<T> list, T element) {
		int index = list.indexOf(element);
		if (index < 0) {
			return;
		}
		list.remove(index);
		undo(() -> list.add(index, element));
	}

	/** Saves the registry with this change in it; what comes back is an error if it could not be. */
	Diagnostic save() {
		Diagnostic outcome = state.persist();
		if (!DdsrDiagnostics.isError(outcome)) {
			saved = true;
			onceSaved.forEach(Runnable::run);
		}
		return outcome;
	}

	/** Takes everything back unless it was saved. */
	@Override
	public void close() {
		while (!saved && !undo.isEmpty()) {
			undo.pop().run();
		}
	}
}
