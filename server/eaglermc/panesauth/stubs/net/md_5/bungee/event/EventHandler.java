package net.md_5.bungee.event;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface EventHandler { byte priority() default 0; }
