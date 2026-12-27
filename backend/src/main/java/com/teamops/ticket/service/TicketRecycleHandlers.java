package com.teamops.ticket.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.teamops.common.storage.FileService;
import com.teamops.recyclebin.service.ChildRecycleHandler;
import com.teamops.recyclebin.service.RecycleBinHandler;
import com.teamops.ticket.entity.TicketAttachment;
import com.teamops.ticket.entity.TicketComment;

/** Ticket replies and attachments in the recycle bin. An internal note's text is left out of its name. */
@Configuration
class TicketRecycleHandlers {

	@Bean
	RecycleBinHandler<TicketComment> ticketCommentRecycleHandler() {
		return ChildRecycleHandler.of(TicketComment.class,
				c -> c.isInternal() ? "Internal note on " + c.getTicket().getCode()
						: "Reply on " + c.getTicket().getCode() + ": " + ChildRecycleHandler.excerpt(c.getBody()),
				c -> c.getTicket().getDepartment(), c -> {
				});
	}

	@Bean
	RecycleBinHandler<TicketAttachment> ticketAttachmentRecycleHandler(FileService fileService) {
		return ChildRecycleHandler.ofFile(TicketAttachment.class, a -> a.getTicket().getCode(),
				a -> a.getTicket().getDepartment(), a -> {
				}, fileService);
	}

}
