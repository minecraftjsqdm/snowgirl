package com.thedims.snowgirl;

import net.minecraft.client.model.PlayerModel;

/** Resolve each pose from timeline time, including after seeking backwards. */
public final class RecordedActions {
    private RecordedActions() {}

    public static void apply(PlayerModel<?> model, Scene scene, Scene.Track track, long tick) {
        float idle=model.rightArm.zRot;
        model.head.resetPose();model.body.resetPose();
        model.leftArm.resetPose();model.rightArm.resetPose();
        model.leftLeg.resetPose();model.rightLeg.resetPose();
        model.rightArm.zRot=idle;model.leftArm.zRot=-idle;
        if(scene!=null&&track!=null) {
            outer: for(var clip:scene.recordings) {
                long local=tick-clip.startTick;
                if(tick<clip.startTick||local>clip.duration)continue;
                for(var actor:clip.actors)if(track.name.equals(RecordedClip.trackName(actor))) {
                    pose(model,clip,actor.id,local);break outer;
                }
            }
        }
        model.hat.copyFrom(model.head);model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);model.leftPants.copyFrom(model.leftLeg);
    }

    private static void pose(PlayerModel<?> m,RecordedClip clip,String actor,long t) {
        boolean crouch=false,sprint=false,use=false,off=false,left=false,walk=false,air=false,swingOff=false;
        long swing=6,jump=10;
        for(var e:clip.events) {
            if(e.tick>t)break;
            if(!actor.equals(e.actor)||e.type==null)continue;
            boolean on=Boolean.parseBoolean(e.value);
            switch(e.type) {
                case "crouch" -> crouch=on;
                case "sprint" -> sprint=on;
                case "use" -> use=on;
                case "offhand" -> off=on;
                case "leftHanded" -> left=on;
                case "walking" -> walk=on;
                case "airborne" -> {air=on;if(!on)jump=10;}
                case "jump" -> jump=t-e.tick;
                case "swingReset" -> {swing=6;jump=10;}
                case "swing" -> {swing=Math.min(6,t-e.tick)+RecordedClip.swingAge(e);swingOff="OFF_HAND".equals(e.value);}
            }
        }
        if(walk||sprint) {
            float stride=(float)Math.sin(t*(sprint?.93:.65))*(sprint?1.1f:.65f);
            m.rightArm.xRot=m.leftLeg.xRot=stride;m.leftArm.xRot=m.rightLeg.xRot=-stride;
        }
        if(air||jump<5){m.leftLeg.xRot=-.45f;m.rightLeg.xRot=.35f;}
        if(crouch) {
            m.body.xRot=.5f;m.head.y+=4;m.body.y+=3;
            m.leftArm.y+=3;m.rightArm.y+=3;m.leftArm.xRot+=.4f;m.rightArm.xRot+=.4f;
            m.leftLeg.z+=4;m.rightLeg.z+=4;
        }
        if(use)(left^off?m.leftArm:m.rightArm).xRot=-1.35f;
        if(swing<6)(left^swingOff?m.leftArm:m.rightArm).xRot-=(float)Math.sin((swing+.5)*Math.PI/6)*1.7f;
    }
}
