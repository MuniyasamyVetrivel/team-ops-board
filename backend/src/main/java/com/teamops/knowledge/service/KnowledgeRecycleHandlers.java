package com.teamops.knowledge.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.teamops.common.storage.FileService;
import com.teamops.knowledge.entity.ArticleAttachment;
import com.teamops.recyclebin.service.ChildRecycleHandler;
import com.teamops.recyclebin.service.RecycleBinHandler;

/** Knowledge base attachments in the recycle bin. */
@Configuration
class KnowledgeRecycleHandlers {

	@Bean
	RecycleBinHandler<ArticleAttachment> articleAttachmentRecycleHandler(FileService fileService) {
		return ChildRecycleHandler.ofFile(ArticleAttachment.class, a -> a.getArticle().getTitle(),
				a -> a.getArticle().getDepartment(), a -> {
				}, fileService);
	}

}
