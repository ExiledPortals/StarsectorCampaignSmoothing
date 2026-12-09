package campaignsmoothing.agent;

import com.sun.tools.attach.VirtualMachine;

public final class AttachHelper {

    private AttachHelper() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.out.println("usage: AttachHelper <game pid> <agent jar> <agent folder>");
            System.exit(2);
        }
        String gamePid = args[0];
        String agentJar = args[1];
        String agentFolder = args[2];
        VirtualMachine gameProcess = VirtualMachine.attach(gamePid);
        try {
            gameProcess.loadAgent(agentJar, agentFolder);
        } finally {
            gameProcess.detach();
        }
        System.out.println("attached to process " + gamePid);
    }
}
