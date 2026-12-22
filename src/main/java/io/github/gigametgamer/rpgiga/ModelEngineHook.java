package io.github.gigametgamer.rpgiga;

import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Integração opcional com o ModelEngine R4. Usa reflexão para que o RPGiga
 * compile e funcione normalmente quando o ModelEngine não estiver instalado.
 */
final class ModelEngineHook {
    private final Method getBlueprint;
    private final Method createActiveModel;
    private final Method getOrCreateModeledEntity;
    private final Method getModel;
    private final Method addModel;
    private final Method setBaseEntityVisible;
    private final Method setSaved;
    private final Method getModeledEntity;
    private final Method getAnimationHandler;
    private final Method playAnimation;
    private final Method stopAnimation;
    private final Method isPlaying;
    private final Method setScale;
    private final Method setHitboxScale;

    private ModelEngineHook(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", true, loader);
        Class<?> modeled = Class.forName("com.ticxo.modelengine.api.model.ModeledEntity", true, loader);
        Class<?> active = Class.forName("com.ticxo.modelengine.api.model.ActiveModel", true, loader);
        getBlueprint = api.getMethod("getBlueprint", String.class);
        createActiveModel = api.getMethod("createActiveModel", String.class);
        getOrCreateModeledEntity = api.getMethod("getOrCreateModeledEntity", Entity.class);
        getModel = modeled.getMethod("getModel", String.class);
        addModel = modeled.getMethod("addModel", active, boolean.class);
        setBaseEntityVisible = modeled.getMethod("setBaseEntityVisible", boolean.class);
        setSaved = modeled.getMethod("setSaved", boolean.class);
        getModeledEntity = api.getMethod("getModeledEntity", Entity.class);
        getAnimationHandler = active.getMethod("getAnimationHandler");
        playAnimation = getAnimationHandler.getReturnType().getMethod("playAnimation", String.class, double.class, double.class, double.class, boolean.class);
        stopAnimation = getAnimationHandler.getReturnType().getMethod("stopAnimation", String.class);
        isPlaying = getAnimationHandler.getReturnType().getMethod("isPlayingAnimation", String.class);
        setScale = active.getMethod("setScale", double.class);
        setHitboxScale = active.getMethod("setHitboxScale", double.class);
    }

    static ModelEngineHook create(Plugin modelEngine) throws ReflectiveOperationException {
        return new ModelEngineHook(modelEngine.getClass().getClassLoader());
    }

    /** @return false se o modelo ainda não foi importado pelo ModelEngine. */
    boolean apply(Entity entity, String modelId, double scale) throws ReflectiveOperationException {
        if (getBlueprint.invoke(null, modelId) == null) return false;
        Object modeled = getOrCreateModeledEntity.invoke(null, entity);
        if (!(getModel.invoke(modeled, modelId) instanceof Optional<?> current) || current.isEmpty()) {
            Object model = createActiveModel.invoke(null, modelId);
            setScale.invoke(model, scale);
            setHitboxScale.invoke(model, scale);
            addModel.invoke(modeled, model, true);
        }
        // O RPGiga reaplica o modelo quando o chefe carrega; não precisa ser salvo na entidade.
        setSaved.invoke(modeled, false);
        setBaseEntityVisible.invoke(modeled, false);
        return true;
    }

    /** Liga ou desliga uma animação contínua, com transição suave. */
    void loop(Entity entity, String modelId, String animation, boolean on) throws ReflectiveOperationException {
        Object modeled = getModeledEntity.invoke(null, entity);
        if (modeled == null || !(getModel.invoke(modeled, modelId) instanceof Optional<?> model) || model.isEmpty()) return;
        Object handler = getAnimationHandler.invoke(model.get());
        if (!on) stopAnimation.invoke(handler, animation);
        else if (!(boolean) isPlaying.invoke(handler, animation)) playAnimation.invoke(handler, animation, 0.6, 0.8, 1.0, true);
    }

    /** Toca uma animação do modelo, se ele estiver aplicado. */
    void play(Entity entity, String modelId, String animation) throws ReflectiveOperationException {
        Object modeled = getModeledEntity.invoke(null, entity);
        if (modeled != null && getModel.invoke(modeled, modelId) instanceof Optional<?> model && model.isPresent()) {
            playAnimation.invoke(getAnimationHandler.invoke(model.get()), animation, 0.1, 0.1, 1.0, true);
        }
    }
}
