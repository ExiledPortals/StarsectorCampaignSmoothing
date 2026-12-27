package campaignsmoothing.patcher;

import static campaignsmoothing.patcher.PatchTestKit.check;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class DistantEntityPatchTest {

    private static final MethodCall ITERATOR_HAS_NEXT = MethodCall.onInterface("java/util/Iterator", "hasNext", "()Z");
    private static final MethodCall IS_EXPIRED = MethodCall.onInterface("com/fs/starfarer/campaign/CampaignEntity",
            "isExpired", "()Z");
    private static final String UNPATCHABLE = "skipped: BaseLocation.advance doesn't have the vanilla entity loop";
    private static final String ALREADY_PATCHED = "skipped: BaseLocation is already patched";

    public static void main(String[] gameJars) throws IOException {
        for (String gameJar : gameJars) {
            byte[] original = PatchTestKit.readClass(gameJar, DistantEntityPatch.TARGET_CLASS);
            redirectsTheEntityAndOrbitAdvance(gameJar, original);
            skipsTheBookkeepingOfDistantObjects(gameJar, original);
            skippedEntitiesGoToTheirLoopsNextEntity(gameJar, original);
            leavesAnAlreadyPatchedClassAlone(gameJar, original);
            leavesLookAlikeLoopsAlone(gameJar, original);
        }
        ignoresOtherClasses();
        PatchTestKit.finish("distant entity patch");
    }

    private static void redirectsTheEntityAndOrbitAdvance(String gameJar, byte[] original) {
        Map<String, Integer> before = countCalls(original);
        byte[] patched = DistantEntityPatch.patch(original);
        check(patched != null, gameJar + ": patch applies");
        if (patched == null) {
            return;
        }
        Map<String, Integer> after = countCalls(patched);
        check(after.getOrDefault("beginLocationStep", 0) == 1, gameJar + ": the location step is announced once");
        check(after.getOrDefault("skipsEntityStep", 0) == 1, gameJar + ": each live entity asks whether to skip its step");
        check(after.getOrDefault("advanceEntity", 0) == 1, gameJar + ": entity advance goes through the hook");
        check(after.getOrDefault("advanceOrbit", 0) == 1, gameJar + ": orbit advance goes through the hook");
        check(after.getOrDefault("entity advance", 0) == before.get("entity advance") - 1,
                gameJar + ": no direct entity advance left in the loop");
        check(after.getOrDefault("orbit advance", 0) == before.get("orbit advance") - 1,
                gameJar + ": only the entity loop's orbit advance was redirected");
    }

    private static void skipsTheBookkeepingOfDistantObjects(String gameJar, byte[] original) {
        byte[] patched = DistantEntityPatch.patch(original);
        if (patched == null) {
            return;
        }
        check(DistantEntityPatch.statusFor(DistantEntityPatch.findPatchSites(original))
                        .equals("patched BaseLocation.advance and advanceEvenIfPaused, map markers included"),
                gameJar + ": both entity loops and the map marker loop are found");
        Map<String, Integer> after = countCalls(patched);
        check(after.getOrDefault("beginBookkeepingStep", 0) == 1, gameJar + ": the bookkeeping step is announced once");
        check(after.getOrDefault("skipsBookkeeping", 0) == 1, gameJar + ": one entity loop asks whether to skip bookkeeping");
        check(after.getOrDefault("skipsIndicatorUpdate", 0) == 1,
                gameJar + ": one entity loop asks whether to skip the map marker update");
    }

    private static void skippedEntitiesGoToTheirLoopsNextEntity(String gameJar, byte[] original) {
        byte[] patched = DistantEntityPatch.patch(original);
        if (patched == null) {
            return;
        }
        Map<String, List<Step>> methods = recordLoopMethods(patched);
        checkSkip(gameJar, methods.get(DistantEntityPatch.ENTITY_LOOP_METHOD), "skipsEntityStep", "isExpired", 0,
                "setContainingLocation");
        checkSkip(gameJar, methods.get(DistantEntityPatch.BOOKKEEPING_LOOP_METHOD), "skipsBookkeeping",
                "setContainingLocation", 1, "setContainingLocation");
        checkSkip(gameJar, methods.get(DistantEntityPatch.BOOKKEEPING_LOOP_METHOD), "skipsIndicatorUpdate",
                "getIndicator", 0, "getIndicator");
        List<Step> bookkeeping = methods.get(DistantEntityPatch.BOOKKEEPING_LOOP_METHOD);
        check(indexOfHookCall(bookkeeping, "skipsIndicatorUpdate") < indexOfHookCall(bookkeeping, "skipsBookkeeping"),
                gameJar + ": the map markers are asked about before the bookkeeping, in the loop that runs first");
    }

    private static void checkSkip(String gameJar, List<Step> steps, String skipHook, String entityCall,
                                  int entityCallArguments, String guardedCall) {
        int hookCall = indexOfHookCall(steps, skipHook);
        check(hookCall >= 0, gameJar + ": " + skipHook + " is called");
        if (hookCall < 0) {
            return;
        }
        Step jump = nextInstruction(steps, hookCall);
        check(jump != null && jump.instruction.opcode == Opcodes.IFNE,
                gameJar + ": " + skipHook + " decides with a jump when the object is skipped");
        if (jump == null || jump.instruction.opcode != Opcodes.IFNE) {
            return;
        }
        check(isLoopHead(steps, jump.jumpTarget), gameJar + ": " + skipHook
                + " jumps to the loop's next-entity check, not into the body or out of the loop");
        check(countGotos(steps, jump.jumpTarget) >= 1, gameJar + ": " + skipHook
                + " jumps where the loop's own skip branch goes");
        int receiver = entityVariableBefore(steps, hookCall);
        check(receiver >= 0 && isReceiverOf(steps, hookCall, entityCall, entityCallArguments, receiver), gameJar + ": "
                + skipHook + " is asked about the same entity the loop calls " + entityCall + " on");
        check(guardedCall.equals(nextCallName(steps, hookCall)),
                gameJar + ": " + skipHook + " comes right before the entity's " + guardedCall);
    }

    private static void leavesAnAlreadyPatchedClassAlone(String gameJar, byte[] original) {
        byte[] patched = DistantEntityPatch.patch(original);
        check(patched != null && DistantEntityPatch.patch(patched) == null,
                gameJar + ": an already patched class isn't patched again");
        if (patched != null) {
            check(DistantEntityPatch.statusFor(DistantEntityPatch.findPatchSites(patched))
                            .equals("skipped: BaseLocation is already patched"),
                    gameJar + ": an already patched class says so");
        }
    }

    private static void leavesLookAlikeLoopsAlone(String gameJar, byte[] original) {
        checkRefused(gameJar, withoutTheExpiredCheck(original), UNPATCHABLE, "a loop without the expired check");
        checkRefused(gameJar, advancingAnotherObject(original), UNPATCHABLE,
                "a loop advancing something other than its entity");
        checkRefused(gameJar, withoutTheEntitysOrbit(original), UNPATCHABLE,
                "a loop that doesn't advance its entity's orbit");
        checkRefused(gameJar, withHookCallIn(original, DistantEntityPatch.ENTITY_LOOP_METHOD), ALREADY_PATCHED,
                "a class with a hook call only in advance");
        checkRefused(gameJar, withHookCallIn(original, DistantEntityPatch.BOOKKEEPING_LOOP_METHOD), ALREADY_PATCHED,
                "a class with a hook call only in advanceEvenIfPaused");
    }

    private static void checkRefused(String gameJar, byte[] classBytes, String expectedStatus, String description) {
        String status = DistantEntityPatch.statusFor(DistantEntityPatch.findPatchSites(classBytes));
        check(DistantEntityPatch.patch(classBytes) == null && status.startsWith(expectedStatus),
                gameJar + ": " + description + " is left alone, got " + status);
    }

    private static byte[] withoutTheExpiredCheck(byte[] original) {
        return rewriteEntityLoop(original, method -> new InstructionVisitor(method) {
            @Override
            void visitCall(Instruction call, boolean isInterface) {
                if (IS_EXPIRED.matches(call)) {
                    mv.visitInsn(Opcodes.POP);
                    mv.visitInsn(Opcodes.ICONST_0);
                } else {
                    super.visitCall(call, isInterface);
                }
            }
        });
    }

    private static byte[] advancingAnotherObject(byte[] original) {
        return rewriteEntityLoop(original, method -> new InstructionVisitor(method) {
            @Override
            void visitCall(Instruction call, boolean isInterface) {
                if (DistantEntityPatch.ENTITY_ADVANCE.matches(call)) {
                    mv.visitInsn(Opcodes.POP);
                    mv.visitInsn(Opcodes.POP);
                    mv.visitVarInsn(Opcodes.ALOAD, 0);
                    mv.visitVarInsn(Opcodes.FLOAD, 1);
                }
                super.visitCall(call, isInterface);
            }
        });
    }

    private static byte[] withoutTheEntitysOrbit(byte[] original) {
        return rewriteEntityLoop(original, method -> new InstructionVisitor(method) {
            private boolean orbitRemoved;

            @Override
            void visitCall(Instruction call, boolean isInterface) {
                if (!orbitRemoved && DistantEntityPatch.ORBIT_ADVANCE.matches(call)) {
                    orbitRemoved = true;
                    mv.visitInsn(Opcodes.POP);
                    mv.visitInsn(Opcodes.POP);
                } else {
                    super.visitCall(call, isInterface);
                }
            }
        });
    }

    private static byte[] withHookCallIn(byte[] original, String methodName) {
        return ClassPatching.rewrite(original, (name, descriptor, method) -> !methodName.equals(name) ? method
                : new MethodVisitor(Opcodes.ASM9, method) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, DistantEntityPatch.HOOK_CLASS, "marker", "()V",
                                false);
                    }
                });
    }

    private static byte[] rewriteEntityLoop(byte[] original,
                                            UnaryOperator<MethodVisitor> rewriter) {
        return ClassPatching.rewrite(original, (name, descriptor, method) ->
                DistantEntityPatch.ENTITY_LOOP_METHOD.equals(name) && descriptor.startsWith("(F")
                        ? rewriter.apply(method) : method);
    }

    private static void ignoresOtherClasses() {
        PatchTestKit.checkIgnoresOtherClasses(new DistantEntityPatch(), DistantEntityPatch.STATUS_PROPERTY, "com/fs/starfarer/campaign/StarSystem");
    }

    private static final class Step {
        final Label label;
        final Instruction instruction;
        final Label jumpTarget;

        Step(Label label, Instruction instruction, Label jumpTarget) {
            this.label = label;
            this.instruction = instruction;
            this.jumpTarget = jumpTarget;
        }
    }

    private static Map<String, List<Step>> recordLoopMethods(byte[] classBytes) {
        Map<String, List<Step>> methods = new HashMap<>();
        ClassPatching.scan(classBytes, (name, descriptor) -> {
            if (!name.equals(DistantEntityPatch.ENTITY_LOOP_METHOD)
                    && !name.equals(DistantEntityPatch.BOOKKEEPING_LOOP_METHOD)) {
                return null;
            }
            List<Step> steps = methods.computeIfAbsent(name, methodName -> new ArrayList<>());
            return stepRecorder(steps);
        });
        return methods;
    }

    private static MethodVisitor stepRecorder(List<Step> steps) {
        return new InstructionVisitor(null) {
            private Label jumpTarget;

            @Override
            void afterInstruction(Instruction instruction) {
                steps.add(new Step(null, instruction, jumpTarget));
                jumpTarget = null;
            }

            @Override
            public void visitJumpInsn(int opcode, Label label) {
                jumpTarget = label;
                super.visitJumpInsn(opcode, label);
            }

            @Override
            public void visitLabel(Label label) {
                steps.add(new Step(label, null, null));
            }
        };
    }

    private static int indexOfHookCall(List<Step> steps, String hookMethod) {
        for (int index = 0; index < steps.size(); index++) {
            Instruction instruction = steps.get(index).instruction;
            if (instruction != null && MethodCall.isStaticCallTo(instruction, DistantEntityPatch.HOOK_CLASS)
                    && hookMethod.equals(instruction.name)) {
                return index;
            }
        }
        return -1;
    }

    private static Step nextInstruction(List<Step> steps, int index) {
        for (int next = index + 1; next < steps.size(); next++) {
            if (steps.get(next).instruction != null) {
                return steps.get(next);
            }
        }
        return null;
    }

    private static String nextCallName(List<Step> steps, int index) {
        for (int next = index + 1; next < steps.size(); next++) {
            Instruction instruction = steps.get(next).instruction;
            if (instruction != null && instruction.name != null && instruction.opcode >= Opcodes.INVOKEVIRTUAL
                    && instruction.opcode <= Opcodes.INVOKEINTERFACE) {
                return instruction.name;
            }
        }
        return null;
    }

    private static boolean isLoopHead(List<Step> steps, Label target) {
        for (int index = 0; index < steps.size(); index++) {
            if (steps.get(index).label == target) {
                Step load = nextInstruction(steps, index);
                int loadIndex = steps.indexOf(load);
                Step call = load == null ? null : nextInstruction(steps, loadIndex);
                return load != null && load.instruction.opcode == Opcodes.ALOAD && call != null
                        && ITERATOR_HAS_NEXT.matches(call.instruction);
            }
        }
        return false;
    }

    private static int countGotos(List<Step> steps, Label target) {
        int gotos = 0;
        for (Step step : steps) {
            if (step.instruction != null && step.instruction.opcode == Opcodes.GOTO && step.jumpTarget == target) {
                gotos++;
            }
        }
        return gotos;
    }

    private static int entityVariableBefore(List<Step> steps, int hookCall) {
        for (int index = hookCall - 1; index >= 0; index--) {
            Instruction instruction = steps.get(index).instruction;
            if (instruction != null && instruction.opcode == Opcodes.ALOAD) {
                return instruction.variable;
            }
        }
        return -1;
    }

    private static boolean isReceiverOf(List<Step> steps, int hookCall, String callName, int arguments,
                                        int variable) {
        for (int distance = 1; distance < steps.size(); distance++) {
            for (int index : new int[] {hookCall - distance, hookCall + distance}) {
                Instruction instruction = index > arguments && index < steps.size()
                        ? steps.get(index).instruction : null;
                if (instruction != null && callName.equals(instruction.name)) {
                    Instruction loaded = steps.get(index - 1 - arguments).instruction;
                    return loaded != null && loaded.is(Opcodes.ALOAD, variable);
                }
            }
        }
        return false;
    }

    private static Map<String, Integer> countCalls(byte[] classBytes) {
        Map<String, Integer> calls = new HashMap<>();
        ClassPatching.scanCalls(classBytes, DistantEntityPatchTest::isLoopMethod,
                (opcode, owner, callName, callDescriptor) -> {
                    if (opcode == Opcodes.INVOKESTATIC && DistantEntityPatch.HOOK_CLASS.equals(owner)) {
                        calls.merge(callName, 1, Integer::sum);
                    } else if (DistantEntityPatch.ENTITY_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        calls.merge("entity advance", 1, Integer::sum);
                    } else if (DistantEntityPatch.ORBIT_ADVANCE.matches(opcode, owner, callName, callDescriptor)) {
                        calls.merge("orbit advance", 1, Integer::sum);
                    }
                });
        return calls;
    }

    private static boolean isLoopMethod(String name, String descriptor) {
        return name.equals(DistantEntityPatch.ENTITY_LOOP_METHOD)
                || name.equals(DistantEntityPatch.BOOKKEEPING_LOOP_METHOD);
    }
}
