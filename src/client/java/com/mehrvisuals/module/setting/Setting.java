package com.mehrvisuals.module.setting;

import java.util.function.Supplier;

public abstract class Setting<T> {
	private final String name;
	private final String description;
	protected T value;
	protected final T defaultValue;
	private Supplier<Boolean> visibility = () -> true;

	protected Setting(String name, String description, T defaultValue) {
		this.name = name;
		this.description = description;
		this.defaultValue = defaultValue;
		this.value = defaultValue;
	}

	public String getName() {
		return name;
	}

	public String getDescription() {
		return description;
	}

	public T getValue() {
		return value;
	}

	public void setValue(T value) {
		this.value = value;
	}

	public T getDefaultValue() {
		return defaultValue;
	}

	public void reset() {
		this.value = defaultValue;
	}

	public Setting<T> visibleWhen(Supplier<Boolean> visibility) {
		this.visibility = visibility;
		return this;
	}

	public boolean isVisible() {
		return visibility.get();
	}
}
