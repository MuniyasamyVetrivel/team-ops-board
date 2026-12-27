package com.teamops.recyclebin.service;

import java.util.function.Consumer;
import java.util.function.Function;

import com.teamops.common.persistence.SoftDeletableEntity;
import com.teamops.common.storage.AttachedFile;
import com.teamops.common.storage.FileService;
import com.teamops.department.entity.Department;

/**
 * Recycle bin rules for a record that belongs to another one (a comment, a checklist item, an attachment, a
 * milestone): it is named after its parent, belongs to its parent's department and may check something before it comes
 * back, usually that its parent is not in the bin itself ({@link RecycleBinService#requireParentLive}).
 */
public final class ChildRecycleHandler<T extends SoftDeletableEntity> implements RecycleBinHandler<T> {

	private static final int EXCERPT = 80;

	private final Class<T> type;

	private final Function<T, String> label;

	private final Function<T, Department> department;

	private final Consumer<T> checkRestore;

	private final Consumer<T> afterPurge;

	private ChildRecycleHandler(Class<T> type, Function<T, String> label, Function<T, Department> department,
			Consumer<T> checkRestore, Consumer<T> afterPurge) {
		this.type = type;
		this.label = label;
		this.department = department;
		this.checkRestore = checkRestore;
		this.afterPurge = afterPurge;
	}

	public static <T extends SoftDeletableEntity> ChildRecycleHandler<T> of(Class<T> type, Function<T, String> label,
			Function<T, Department> department, Consumer<T> checkRestore) {
		return new ChildRecycleHandler<>(type, label, department, checkRestore, child -> {
		});
	}

	/** For attachments: "report.pdf (TSK-000012)", and the permanent delete removes the stored file too. */
	public static <T extends AttachedFile> ChildRecycleHandler<T> ofFile(Class<T> type, Function<T, String> parentName,
			Function<T, Department> department, Consumer<T> checkRestore, FileService fileService) {
		return new ChildRecycleHandler<>(type,
				attachment -> attachment.getFile().getOriginalName() + " (" + parentName.apply(attachment) + ")",
				department, checkRestore, attachment -> fileService.delete(attachment.getFile()));
	}

	/** The start of a longer text, on one line. */
	public static String excerpt(String text) {
		String line = text.replaceAll("\\s+", " ").trim();
		return line.length() <= EXCERPT ? line : line.substring(0, EXCERPT - 1).trim() + "…";
	}

	@Override
	public Class<T> type() {
		return type;
	}

	@Override
	public String label(T entity) {
		return label.apply(entity);
	}

	@Override
	public Long departmentOf(T entity) {
		Department owner = department.apply(entity);
		return owner == null ? null : owner.getId();
	}

	@Override
	public void checkRestore(T entity) {
		checkRestore.accept(entity);
	}

	@Override
	public void afterPurge(T entity) {
		afterPurge.accept(entity);
	}

}
