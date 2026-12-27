package com.teamops.task.service;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.teamops.common.storage.FileService;
import com.teamops.recyclebin.service.RecycleBinHandler;
import com.teamops.recyclebin.service.RecycleBinService;
import com.teamops.task.entity.Task;
import com.teamops.task.entity.TaskAttachment;
import com.teamops.task.entity.TaskChecklistItem;
import com.teamops.task.entity.TaskComment;
import com.teamops.task.repository.TaskAttachmentRepository;

import lombok.RequiredArgsConstructor;

/**
 * A task in the recycle bin keeps its comments, checklist, attachments, watchers, tags and history. The permanent
 * delete removes the attachments' stored files and the children that were in the bin on their own; the rest go with
 * the row (database cascades).
 */
@Component
@RequiredArgsConstructor
class TaskRecycleHandler implements RecycleBinHandler<Task> {

	private final TaskAttachmentRepository attachmentRepository;

	private final FileService fileService;

	private final RecycleBinService recycleBin;

	@Override
	public Class<Task> type() {
		return Task.class;
	}

	@Override
	public void beforePurge(Task task) {
		Map<String, Long> ofTask = Map.of("task_id", task.getId());
		recycleBin.purgeChildren(TaskComment.class, ofTask);
		recycleBin.purgeChildren(TaskChecklistItem.class, ofTask);
		recycleBin.purgeChildren(TaskAttachment.class, ofTask);
		for (TaskAttachment attachment : attachmentRepository.findByTaskIdOrderByAddedAtAsc(task.getId())) {
			attachmentRepository.delete(attachment);
			fileService.delete(attachment.getFile());
		}
		attachmentRepository.flush();
	}

}
