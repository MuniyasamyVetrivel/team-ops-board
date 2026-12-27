package com.teamops.recyclebin.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.teamops.recyclebin.entity.RecycleBinItem;

class ChildRecycleHandlerTest {

	@Test
	void excerptsAreOneShortLine() {
		assertThat(ChildRecycleHandler.excerpt(" Two\n  lines ")).isEqualTo("Two lines");
		assertThat(ChildRecycleHandler.excerpt("x".repeat(200))).hasSize(80).endsWith("…");
	}

	/** Nobody can be asked to type a whole comment to delete it for good. */
	@Test
	void aLongNameIsConfirmedWithTheRecordNumber() {
		assertThat(RecycleBinService.confirmationText(item("notes.txt (TSK-000012)"))).isEqualTo("notes.txt (TSK-000012)");
		assertThat(RecycleBinService.confirmationText(item("Comment on TSK-000012: " + "x".repeat(60))))
			.isEqualTo("Task comment #7");
	}

	private static RecycleBinItem item(String label) {
		return new RecycleBinItem("TASK_COMMENT", 7L, label, "TASKS", null, Instant.EPOCH, null);
	}

}
