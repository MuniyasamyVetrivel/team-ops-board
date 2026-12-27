package com.teamops.task.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.teamops.common.storage.FileService;
import com.teamops.recyclebin.service.ChildRecycleHandler;
import com.teamops.recyclebin.service.RecycleBinHandler;
import com.teamops.recyclebin.service.RecycleBinService;
import com.teamops.task.entity.Task;
import com.teamops.task.entity.TaskAttachment;
import com.teamops.task.entity.TaskChecklistItem;
import com.teamops.task.entity.TaskComment;

/** A task's comments, checklist items and attachments in the recycle bin: each comes back only while its task is live. */
@Configuration
class TaskChildRecycleHandlers {

	@Bean
	RecycleBinHandler<TaskComment> taskCommentRecycleHandler(RecycleBinService recycleBin) {
		return ChildRecycleHandler.of(TaskComment.class,
				c -> "Comment on " + c.getTask().getCode() + ": " + ChildRecycleHandler.excerpt(c.getBody()),
				c -> c.getTask().getDepartment(),
				c -> recycleBin.requireParentLive(Task.class, c.getTask().getId(), "comment", "task"));
	}

	@Bean
	RecycleBinHandler<TaskChecklistItem> taskChecklistRecycleHandler(RecycleBinService recycleBin) {
		return ChildRecycleHandler.of(TaskChecklistItem.class,
				i -> ChildRecycleHandler.excerpt(i.getContent()) + " (" + i.getTask().getCode() + ")",
				i -> i.getTask().getDepartment(),
				i -> recycleBin.requireParentLive(Task.class, i.getTask().getId(), "checklist item", "task"));
	}

	@Bean
	RecycleBinHandler<TaskAttachment> taskAttachmentRecycleHandler(RecycleBinService recycleBin,
			FileService fileService) {
		return ChildRecycleHandler.ofFile(TaskAttachment.class, a -> a.getTask().getCode(),
				a -> a.getTask().getDepartment(),
				a -> recycleBin.requireParentLive(Task.class, a.getTask().getId(), "attachment", "task"), fileService);
	}

}
