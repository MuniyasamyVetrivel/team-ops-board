package com.teamops.poc.service;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.teamops.common.exception.ApiException;
import com.teamops.common.storage.FileService;
import com.teamops.poc.entity.ContactAttachment;
import com.teamops.poc.entity.PointOfContact;
import com.teamops.poc.repository.ContactAttachmentRepository;
import com.teamops.recyclebin.service.ChildRecycleHandler;
import com.teamops.recyclebin.service.RecycleBinHandler;
import com.teamops.recyclebin.service.RecycleBinService;

/** POC Directory records in the recycle bin: a contact keeps its attachments until it is purged, files included. */
@Configuration
class PocRecycleHandlers {

	@Bean
	RecycleBinHandler<PointOfContact> pointOfContactRecycleHandler(RecycleBinService recycleBin,
			ContactAttachmentRepository attachments, FileService fileService) {
		return new RecycleBinHandler<>() {

			@Override
			public Class<PointOfContact> type() {
				return PointOfContact.class;
			}

			@Override
			public String label(PointOfContact contact) {
				return name(contact);
			}

			@Override
			public void beforePurge(PointOfContact contact) {
				recycleBin.purgeChildren(ContactAttachment.class, Map.of("contact_id", contact.getId()));
				for (ContactAttachment attachment : attachments.findByContactIdOrderByAddedAtAscIdAsc(contact.getId())) {
					attachments.delete(attachment);
					fileService.delete(attachment.getFile());
				}
			}

		};
	}

	@Bean
	RecycleBinHandler<ContactAttachment> contactAttachmentRecycleHandler(RecycleBinService recycleBin,
			ContactAttachmentRepository attachments, FileService fileService) {
		return ChildRecycleHandler.ofFile(ContactAttachment.class, a -> name(a.getContact()), a -> null, a -> {
			recycleBin.requireParentLive(PointOfContact.class, a.getContact().getId(), "attachment", "contact");
			// Already counted here: a restore check runs with the attachment back in place.
			if (attachments.countByContactId(a.getContact().getId()) > PocDirectoryService.MAX_ATTACHMENTS) {
				throw ApiException.conflict("RESTORE_CONFLICT", "The contact already has "
						+ PocDirectoryService.MAX_ATTACHMENTS + " attachments. Remove one first.");
			}
		}, fileService);
	}

	private static String name(PointOfContact contact) {
		return contact.getFullName() + " – " + contact.getCompanyName();
	}

}
